package demo.tower;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/** What happens with the words of the language model. The model itself is not needed for this. */
class WordsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 27);

    @Test
    void aFormBecomesSettings() {
        var a = Wish.check("Sure: {\"event\":\"dusk\",\"wind\":\"strong\",\"from\":\"east\",\"lost\":2,\"part\":\"launch\"}", DAY);
        assertEquals("launch", a.go());
        assertEquals(13f, a.wind());
        assertEquals(90f, a.from());
        assertEquals(2, a.lost());
        assertEquals(17.78 + 0.4, a.hour(), 0.1); // the Sun sets at 17:47 there
        assertNull(a.pilot());
        assertNull(a.date());
    }

    @Test
    void theShipHasItsOwnWay() {
        assertEquals("dive", Wish.check("{\"craft\":\"ship\",\"part\":\"catch\"}", DAY).go());
        assertEquals("entry", Wish.check("{\"part\":\"entry\"}", DAY).go());
        assertArrayEquals(new boolean[] {true, true, false, true, true, true, true, true, true, true, true, true, true}, Wish.works(1, true));
    }

    @Test
    void nonsenseChangesNothing() {
        assertEquals(new Wish.Answer(null, null, null, null, null, null, null, null), Wish.check("I am a teapot", DAY));
        assertEquals(new Wish.Answer(null, null, null, null, null, null, null, null), Wish.check("{\"clock\":\"99:99\",\"wind\":\"blue\",\"month\":13,\"lost\":-4,\"part\":7}", DAY));
        assertEquals(25f, Wish.check("{\"wind\":400}", DAY).wind());
    }

    @Test
    void onlyMeasuredNumbersPass() {
        var facts = List.of("Landing burn at 1,645 m and 387 m/s", "Caught: 1.1 m from the middle");
        assertTrue(Report.honest("It lit at 1645 m and was caught 1.1 m from the middle.", facts));
        assertFalse(Report.honest("It lit at 1,645 m, 25 seconds before the catch.", facts));
        assertFalse(Report.honest("", facts));
    }
}
