package com.exteragram.messenger.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AppUtilsTest {

    @Test
    public void compareVersionValues_handlesDottedAndPreReleaseVersions() {
        assertTrue(AppUtils.compareVersionValues("13.2.2.1", "13.2.2") > 0);
        assertEquals(0, AppUtils.compareVersionValues("13.2.2.0", "13.2.2"));
        assertTrue(AppUtils.compareVersionValues("1.2.3", "1.2.4") < 0);
        assertEquals(0, AppUtils.compareVersionValues("1.2.3-beta", "1.2.3"));
        assertTrue(AppUtils.compareVersionValues("2.0-rc1", "1.9.9") > 0);
        assertEquals(0, AppUtils.compareVersionValues(null, null));
        assertTrue(AppUtils.compareVersionValues(null, "1.0") < 0);
        assertTrue(AppUtils.compareVersionValues("1.0", null) > 0);
    }

    @Test
    public void compareVersions_evaluatesOperatorsSafely() {
        assertTrue(AppUtils.compareVersions(">=", "13.2.2.1", "13.2.2"));
        assertTrue(AppUtils.compareVersions(">", "13.2.2.1", "13.2.2"));
        assertTrue(AppUtils.compareVersions("==", "1.2.3-beta", "1.2.3"));
        assertFalse(AppUtils.compareVersions("<", "13.2.2.1", "13.2.2"));
    }
}
