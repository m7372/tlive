package com.example.streamfetcher;
import org.junit.Test;
import static org.junit.Assert.*;
public class ReleaseVersionTest {
    @Test public void offersFutureVersion() { assertTrue(ReleaseVersion.isNewer("v1.1", "1.0")); }
    @Test public void comparesNumerically() { assertTrue(ReleaseVersion.isNewer("v1.10", "1.9")); }
    @Test public void skipsSameVersion() { assertFalse(ReleaseVersion.isNewer("v1.0.0", "1.0")); }
    @Test public void skipsDowngrade() { assertFalse(ReleaseVersion.isNewer("v1.0", "1.1")); }
    @Test public void skipsPrerelease() { assertFalse(ReleaseVersion.isNewer("v2.0-beta", "1.0")); }
    @Test public void skipsInvalidTag() { assertFalse(ReleaseVersion.isNewer("latest", "1.0")); }
}
