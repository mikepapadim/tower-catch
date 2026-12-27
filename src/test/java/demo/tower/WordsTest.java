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
    void onlyWhatWasMeasuredPasses() {
        var facts = List.of(new Report.Fact("Its engines lit for the landing at a height of 1,863 m.", "engine", "burn", "lit "), new Report.Fact("The arms caught it, 0.4 m from the middle.", "caught", "middle"));
        assertTrue(Report.honest("The engines lit at 1863 m. The tower caught it 0.4 m from the middle.", facts, true));
        assertFalse(Report.honest("It landed at 1,863 m. The tower caught it.", facts, true), "a true number in a wrong place");
        assertFalse(Report.honest("The engines lit 25 seconds before the tower caught it.", facts, true), "a number that nobody measured");
        assertFalse(Report.honest("The tower caught it.", facts, false), "the wrong end");
        assertFalse(Report.honest("The booster was lost.", facts, true), "the wrong end");
        assertFalse(Report.honest("A fine flight.", facts, true), "no end");
        assertFalse(Report.honest("The engines failed. The tower caught it.", facts, true), "nobody said that");
        assertFalse(Report.honest("Three engines lit. The tower caught it.", facts, true), "a number in words");
        assertFalse(Report.honest("The tower caught it because the engines lit.", facts, true), "a cause");
        assertFalse(Report.honest("", facts, true));
    }
}
