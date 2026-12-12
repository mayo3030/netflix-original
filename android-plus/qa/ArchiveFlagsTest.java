package com.minaflix.updatable;
import android.content.pm.PackageManager;
import org.junit.Test;
import static org.junit.Assert.*;

@SuppressWarnings("deprecation")
public final class ArchiveFlagsTest {
    @Test public void requestApkCertificateCollectionAndCurrentSigner() {
        for(int sdk:new int[]{26,27,28,29,30,35,36}) {
            int mask=Releases.archiveFlags(sdk);
            assertTrue((mask & PackageManager.GET_SIGNATURES)!=0);
            assertEquals(sdk>=28,(mask & PackageManager.GET_SIGNING_CERTIFICATES)!=0);
        }
    }
}
