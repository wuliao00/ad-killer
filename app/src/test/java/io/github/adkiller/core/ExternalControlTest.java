package io.github.adkiller.core;

import org.junit.Test;
import static org.junit.Assert.*;

public final class ExternalControlTest {
    @Test public void onlyAcceptsTwoExactActions() {
        assertEquals(ExternalControl.Request.PAUSE, ExternalControl.parse(ExternalControl.PAUSE, false));
        assertEquals(ExternalControl.Request.OPEN, ExternalControl.parse(ExternalControl.OPEN, false));
        for (String action : new String[]{null,"","PAUSE","io.github.adkiller.action.ENABLE",
                "io.github.adkiller.action.BACK", ExternalControl.PAUSE + " ", "io.github.adkiller.action.IMPORT"})
            assertEquals(ExternalControl.Request.REJECT, ExternalControl.parse(action, false));
    }
    @Test public void uriCannotSmuggleArguments() {
        assertEquals(ExternalControl.Request.REJECT, ExternalControl.parse(ExternalControl.PAUSE, true));
        assertEquals(ExternalControl.Request.REJECT, ExternalControl.parse(ExternalControl.OPEN, true));
    }
}
