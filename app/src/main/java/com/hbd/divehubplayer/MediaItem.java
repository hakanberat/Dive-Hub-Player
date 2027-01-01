package com.hbd.divehubplayer;

import android.net.Uri;
import java.util.Locale;

final class MediaItem {
    final Uri uri;
    final String title, artist, detail;
    final long duration;
    final boolean video;
    MediaItem(Uri uri, String title, String artist, String detail, long duration, boolean video) {
        this.uri=uri; this.title=title; this.artist=artist; this.detail=detail;
        this.duration=Math.max(0,duration); this.video=video;
    }
    boolean matches(String query) {
        String q=query.toLowerCase(Locale.ROOT).trim();
        return (title+" "+artist+" "+detail).toLowerCase(Locale.ROOT).contains(q);
    }
    static String time(long millis) {
        long seconds=Math.max(0,millis)/1000;
        return seconds>=3600?String.format(Locale.US,"%d:%02d:%02d",seconds/3600,(seconds/60)%60,seconds%60):
            String.format(Locale.US,"%02d:%02d",seconds/60,seconds%60);
    }
}
