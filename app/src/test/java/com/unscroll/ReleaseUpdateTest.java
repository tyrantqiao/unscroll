package com.unscroll;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ReleaseUpdateTest {
    @Test public void comparesVersionPartsNumericallyWithOptionalTagPrefix() {
        assertTrue(ReleaseUpdate.compareVersions("v0.10.0", "0.9.9") > 0);
        assertTrue(ReleaseUpdate.compareVersions("0.4.9", "0.4.10") < 0);
        assertEquals(0, ReleaseUpdate.compareVersions("v0.4.0", "0.4.0"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsPrereleaseVersion() {
        ReleaseUpdate.compareVersions("v0.5.0-beta.1", "0.4.0");
    }
}
