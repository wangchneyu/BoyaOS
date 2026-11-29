package com.kaoyan.boya.service;

import com.kaoyan.boya.domain.entity.FsrsCard;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FsrsEngineServiceTest {

    private final FsrsEngineService service = new FsrsEngineService(null, null, null, null);

    @Test
    void newCardProgressionAndTargetRetentionScaling() {
        FsrsCard card = new FsrsCard();
        card.setState("NEW");
        card.setDifficulty(5.0);
        card.setStability(0.0);

        var again = service.calculateNext(card, 1, 0.0, 0.90);
        assertEquals("LEARNING", again.nextState());
        assertTrue(again.scheduledDays() < 0.1);

        var good = service.calculateNext(card, 3, 0.0, 0.90);
        assertEquals("LEARNING", good.nextState());
        assertEquals(1.0, good.scheduledDays());

        var easy = service.calculateNext(card, 4, 0.0, 0.90);
        assertEquals("REVIEW", easy.nextState());
        assertTrue(easy.scheduledDays() > 10.0);

        double interval90 = service.nextInterval(15.0, 0.90);
        double interval93 = service.nextInterval(15.0, 0.93);
        assertTrue(interval93 < interval90, "Higher target retention (0.93) should tighten review interval");
    }

    @Test
    void reviewCardRecallGrowsAndLapseShrinksStability() {
        FsrsCard card = new FsrsCard();
        card.setState("REVIEW");
        card.setDifficulty(5.2);
        card.setStability(12.0);

        var recallGood = service.calculateNext(card, 3, 12.0, 0.90);
        assertEquals("REVIEW", recallGood.nextState());
        assertTrue(recallGood.nextS() > 12.0);

        var lapse = service.calculateNext(card, 1, 12.0, 0.90);
        assertEquals("RELEARNING", lapse.nextState());
        assertTrue(lapse.nextS() < 12.0);
        assertTrue(lapse.scheduledDays() < 0.1);
    }
}
