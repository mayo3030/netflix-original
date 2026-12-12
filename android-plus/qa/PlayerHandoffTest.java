package com.minaflix.updatable;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class PlayerHandoffTest {
    public static class Phone extends Activity {
        List<Intent> requests=new ArrayList<>();
        int reject=0;
        @Override public void startActivity(Intent i){
            requests.add(i);
            if(requests.size()<=reject)throw new ActivityNotFoundException();
        }
    }
    @Test public void unavailableWatchGoesToDetailsOrBrowser(){
        try(org.robolectric.android.controller.ActivityController<Phone> c=Robolectric.buildActivity(Phone.class).setup()){
            Phone a=c.get();Playback playback=new Playback(a);a.reject=1;
            assertEquals(Routes.Result.TITLE,playback.open("81307099",true));
            assertEquals("https://www.netflix.com/title/81307099",a.requests.get(1).getDataString());
            assertEquals(Routes.APP,a.requests.get(1).getPackage());
            a.requests.clear();a.reject=2;
            assertEquals(Routes.Result.BROWSER,playback.open("81307099",true));
            Intent tab=a.requests.get(2);
            assertTrue(tab.hasExtra("android.support.customtabs.extra.SESSION"));
            assertEquals("https://www.netflix.com/title/81307099",tab.getDataString());
            a.requests.clear();a.reject=20;
            assertEquals(Routes.Result.UNAVAILABLE,playback.open("81307099",true));
        }
    }
    @Test public void pipSettingsUsesOnlyNetflixPackageAndHasSystemFallback(){
        try(org.robolectric.android.controller.ActivityController<Phone> c=Robolectric.buildActivity(Phone.class).setup()){
            Phone a=c.get();Playback playback=new Playback(a);a.reject=2;
            assertTrue(playback.pictureInPictureSettings());
            assertEquals("package:com.netflix.mediaclient",a.requests.get(0).getDataString());
            assertEquals("android.settings.PICTURE_IN_PICTURE_SETTINGS",a.requests.get(0).getAction());
            assertEquals("android.settings.APPLICATION_DETAILS_SETTINGS",a.requests.get(2).getAction());
            assertEquals("package:com.netflix.mediaclient",a.requests.get(2).getDataString());
        }
    }
}
