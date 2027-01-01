package com.hbd.divehubplayer;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;
import android.os.Build;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;

final class MediaLibrary {
    static ArrayList<MediaItem> scan(ContentResolver resolver, boolean video) {
        ArrayList<MediaItem> list=new ArrayList<>();
        HashSet<String> seen=new HashSet<>();
        // VOLUME_EXTERNAL is the merged index for primary storage and removable media.
        Uri base=video?MediaStore.Video.Media.EXTERNAL_CONTENT_URI:MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] cols=video? new String[]{"_id","title","_display_name","duration","mime_type"}:
            new String[]{"_id","title","_display_name","duration","mime_type","artist","album"};
        try(Cursor c=resolver.query(base,cols,null,null,"title COLLATE NOCASE ASC")) {
            if(c==null)return list;
            while(c.moveToNext()) {
                Uri uri=ContentUris.withAppendedId(base,c.getLong(0));
                if(!seen.add(uri.toString()))continue;
                String filename=clean(c.getString(2),"Unknown file");
                String title=clean(c.getString(1),filename);
                if(video && title.equals(filename)) {
                    int dot=title.lastIndexOf('.');
                    if(dot>0)title=title.substring(0,dot);
                }
                String artist=video?"Video":clean(c.getString(5),"Unknown artist");
                String detail=video?filename:clean(c.getString(6),filename);
                list.add(new MediaItem(uri,title,artist,detail,c.getLong(3),video));
            }
        }
        Collections.sort(list,Comparator.comparing(i->i.title,String.CASE_INSENSITIVE_ORDER));
        return list;
    }
    static String clean(String s,String fallback) {
        return s==null||s.trim().isEmpty()||s.equalsIgnoreCase("<unknown>")?fallback:s.trim();
    }
}
