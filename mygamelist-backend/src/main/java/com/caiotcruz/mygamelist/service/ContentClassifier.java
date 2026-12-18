package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.dto.CatalogGame;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

public final class ContentClassifier {
    private ContentClassifier() {}
    public enum Rating { UNKNOWN, STANDARD, MATURE, EXPLICIT }
    private static final Pattern STRONG = Pattern.compile(
        "\\b(hentai|eroge|porn|porno|pornographic|pornografia|pornography|creampie|sex simulator|sex game|sex games|explicit sex|sexo explicito|hardcore sex|sexual acts simulator)\\b");
    private static final Pattern EROTIC = Pattern.compile("\\b(erotic|erotica|erotico|adult game|adult games|sexually explicit)\\b");

    private static final Pattern EXPLICIT_DESCRIPTION = Pattern.compile(
        "\\b(hentai game|pornographic game|porn game|sex simulator|explicit sex scenes|sexo explicito|jogo pornografico)\\b");

    private static String normalize(String value) {
        return value==null ? "" : Normalizer.normalize(value,Normalizer.Form.NFD)
            .toLowerCase(Locale.ROOT).replaceAll("\\p{M}","").replaceAll("[^a-z0-9]+"," ").trim();
    }

    public static Rating classify(CatalogGame game) {
        return classify(game.name(),game.description(),game.tags(),game.esrb());
    }

    static Rating classify(String title,String description,List<CatalogGame.Tag> tags,CatalogGame.Tag esrb) {
        var labels=new HashSet<String>();
        if(tags!=null) for(var tag:tags) if(tag!=null) {
            labels.add(normalize(tag.slug()));
            labels.add(normalize(tag.name()));
        }
        String name=normalize(title);
        String body=normalize(description);
        if(EXPLICIT_DESCRIPTION.matcher(body).find() || STRONG.matcher(name).find() || labels.stream().anyMatch(t->STRONG.matcher(t).find()))
            return Rating.EXPLICIT;

        // Count distinct signals, not occurrences or translations of the same tag.
        String age=esrb==null ? "" : normalize(esrb.slug())+" "+normalize(esrb.name());
        boolean adults=age.contains("adults only") || labels.contains("adults only");
        boolean erotic=EROTIC.matcher(name).find() || labels.stream().anyMatch(t->EROTIC.matcher(t).find());
        boolean nsfw=labels.contains("nsfw") || name.matches(".*\\bnsfw\\b.*");
        int score=(adults?2:0)+(nsfw?4:0)+(erotic?4:0)
            +(labels.contains("nudity")?1:0)+(labels.contains("sexual content")?1:0)
            +(STRONG.matcher(body).find()?4:EROTIC.matcher(body).find()?2:0);
        if(score>=5) return Rating.EXPLICIT;
        if(score>0 || age.contains("mature")) return Rating.MATURE;
        return esrb==null && labels.isEmpty() ? Rating.UNKNOWN : Rating.STANDARD;
    }
}
