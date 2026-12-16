package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.dto.ComparisonEntry;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProfileComparisonTest {
    ComparisonEntry entry(long owner, long id, Integer rating, String genres, boolean favorite) {
        return new ComparisonEntry(owner, id, "Game " + id, null, genres, rating, favorite);
    }

    @Test void insufficientEvidenceKeepsCommonGamesWithoutInventingAScore() {
        var result = ProfileComparison.calculate(1L, "B", List.of(
            entry(1,1,0,null,false), entry(2,1,8,null,false),
            entry(1,2,1,null,false), entry(2,2,10,null,false)));
        assertNull(result.compatibility());
        assertEquals(1,result.paired());
        assertEquals(0,result.ratings());
        assertNull(result.common().get(0).mine());
        assertNull(result.sameFavorite());
        assertNull(result.genres());
        assertEquals(100,result.overlap());
        assertNull(ProfileComparison.calculate(1L,"B",List.of()).overlap());
    }

    @Test void missingFactorsAreRenormalized() {
        List<ComparisonEntry> data = new ArrayList<>();
        for (int i=1;i<=3;i++) {
            data.add(entry(1,i,10,null,i==1));
            data.add(entry(2,i,10,null,false));
        }
        assertEquals(100,ProfileComparison.calculate(1L,"B",data).compatibility());
        data.add(entry(2,4,null,null,false));
        var result = ProfileComparison.calculate(1L,"B",data);
        assertEquals(86,result.overlap());
        assertEquals(97,result.compatibility());
    }

    @Test void weightedResultIsSymmetricAndGenresAreNormalizedPerGame() {
        var data = new ArrayList<ComparisonEntry>();
        for (int i=1;i<=3;i++) {
            data.add(entry(1,i,10,"action,rpg",i==1));
            data.add(entry(2,i,7,"action,rpg",i==2));
        }
        data.add(entry(2,4,10,"strategy",false));
        var result = ProfileComparison.calculate(1L,"B",data);
        var inverse = ProfileComparison.calculate(2L,"A",data);
        assertEquals(67,result.ratings());
        assertEquals(75,result.genres());
        assertEquals(List.of("action","rpg"),result.sharedGenres());
        assertFalse(result.sameFavorite());
        assertEquals(66,result.compatibility());
        assertEquals(result.compatibility(),inverse.compatibility());
        assertEquals(result.common().get(0).mine(),inverse.common().get(0).theirs());
    }
}
