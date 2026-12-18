package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.dto.*;
import com.caiotcruz.mygamelist.dto.CatalogGame.Tag;
import static org.junit.jupiter.api.Assertions.*;
import static com.caiotcruz.mygamelist.service.ContentClassifier.Rating.*;
import org.junit.jupiter.api.Test;
import java.util.*;

class ContentClassifierTest {
    @Test void separateMatureThemesFromPornography() {
        Tag mature=new Tag("mature","Mature");
        assertEquals(MATURE,ContentClassifier.classify("Until Dawn","Survival horror",List.of(new Tag("gore","Gore")),mature));
        assertEquals(MATURE,ContentClassifier.classify("Cyberpunk 2077",null,
            List.of(new Tag("nudity","Nudity"),new Tag("sexual-content","Sexual Content")),mature));
        assertEquals(UNKNOWN,ContentClassifier.classify("Esport Simulator",null,null,null));
        assertEquals(EXPLICIT,ContentClassifier.classify("CREAMPIE: Girls",null,null,null));
        assertEquals(EXPLICIT,ContentClassifier.classify("Adventure",null,
            List.of(new Tag("nsfw","NSFW"),new Tag("erotic","Erotic")),null));
    }

    @Test void rawgTagsSurviveCacheSerialization() throws Exception {
        var json=tools.jackson.databind.json.JsonMapper.builder().build();
        var item=json.readValue("""
            {"id":42,"name":"Test","tags":[{"id":33,"slug":"hentai","name":"Hentai"}],
             "esrb_rating":{"id":4,"slug":"mature","name":"Mature"}}
            """,GameResultDTO.class);
        var cached=json.readValue(json.writeValueAsString(item),GameResultDTO.class);
        assertEquals(EXPLICIT,ContentClassifier.classify(cached));
        assertEquals("mature",cached.esrb().slug());
    }
}
