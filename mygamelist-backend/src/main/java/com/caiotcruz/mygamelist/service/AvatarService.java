package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.infra.security.SecurityRejection;
import com.caiotcruz.mygamelist.model.User;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@lombok.RequiredArgsConstructor
public class AvatarService {
    private static final int SIDE=320, LIMIT=128*1024;
    private static final String PREFIX="data:image/jpeg;base64,";
    private final JdbcTemplate db;
    private final Semaphore decoders=new Semaphore(2);

    private static SecurityRejection invalid() {
        return new SecurityRejection(400,"AVATAR_INVALID","Imagem inválida. Selecione outra foto e tente novamente.",0);
    }

    // Accept only the bounded, square JPEG produced by the profile editor.
    // Inspect the frame before allocating pixels. Never store original bytes or metadata.
    byte[] normalize(String data) {
        if(!data.startsWith(PREFIX) || data.length()>PREFIX.length()+4*((LIMIT+2)/3)) throw invalid();
        if(!decoders.tryAcquire()) throw new SecurityRejection(503,"AVATAR_BUSY","Tente novamente em instantes.",2);
        try {
            byte[] raw=Base64.getDecoder().decode(data.substring(PREFIX.length()));
            int n=raw.length;
            if(n<4 || n>LIMIT || raw[0]!=-1 || raw[1]!=(byte)0xd8 ||
               raw[n-2]!=-1 || raw[n-1]!=(byte)0xd9) throw invalid();
            var reader=ImageIO.getImageReadersByFormatName("JPEG").next();
            try(var input=new MemoryCacheImageInputStream(new ByteArrayInputStream(raw))) {
                boolean[] warnings={false};
                reader.addIIOReadWarningListener((source,message)->warnings[0]=true);
                reader.setInput(input,true,true);
                if(reader.getWidth(0)!=SIDE || reader.getHeight(0)!=SIDE) throw invalid();
                var image=reader.read(0);
                if(warnings[0] || image.getWidth()!=SIDE || image.getHeight()!=SIDE) throw invalid();
                var clean=new BufferedImage(SIDE,SIDE,BufferedImage.TYPE_INT_RGB);
                var graphics=clean.createGraphics();
                try {graphics.drawImage(image,0,0,null);} finally {graphics.dispose();}
                var result=new ByteArrayOutputStream();
                try(var output=new MemoryCacheImageOutputStream(result)) {
                    if(!ImageIO.write(clean,"jpeg",output)) throw invalid();
                }
                if(result.size()>LIMIT) throw invalid();
                return result.toByteArray();
            } finally {reader.dispose();}
        } catch(IOException | IllegalArgumentException | IndexOutOfBoundsException e) {
            throw invalid();
        } finally {decoders.release();}
    }

    // Called after acquiring the owner lock, in the same transaction as the profile update.
    public void update(User owner,String data) {
        if(data==null || data.equals(owner.getProfilePicture())) return;
        if(data.isEmpty()){
            db.update("DELETE FROM tb_avatars WHERE user_id=?",owner.getId());
            owner.setProfilePicture(null);
            return;
        }
        var jpeg=normalize(data);
        var revision=UUID.randomUUID();
        db.update("""
            INSERT INTO tb_avatars(user_id,revision,jpeg) VALUES (?,?,?)
            ON CONFLICT (user_id) DO UPDATE SET revision=excluded.revision,jpeg=excluded.jpeg
            """,owner.getId(),revision,jpeg);
        owner.setProfilePicture("avatar:"+revision);
    }

    public byte[] load(UUID revision,Long viewer) {
        return db.query("""
            SELECT a.jpeg FROM tb_avatars a JOIN tb_users u ON u.id=a.user_id
            WHERE a.revision=? AND u.profile_picture='avatar:'||a.revision::text
              AND NOT EXISTS (SELECT 1 FROM tb_user_blocks b
                 WHERE (b.blocker_id=? AND b.blocked_id=a.user_id)
                    OR (b.blocker_id=a.user_id AND b.blocked_id=?))
            """,(rs,i)->rs.getBytes(1),revision,viewer,viewer).stream().findFirst()
            .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Foto indisponível."));
    }
}
