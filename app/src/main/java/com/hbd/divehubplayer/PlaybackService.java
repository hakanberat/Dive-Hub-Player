package com.hbd.divehubplayer;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.*;
import android.media.session.*;
import android.os.*;
import android.view.Surface;
import java.util.*;

public final class PlaybackService extends Service {
    static final String CHANNEL="pulse_playback";
    static final String START="com.hbd.divehubplayer.START", PLAY="com.hbd.divehubplayer.PLAY", PAUSE="com.hbd.divehubplayer.PAUSE",
        NEXT="com.hbd.divehubplayer.NEXT", PREV="com.hbd.divehubplayer.PREV", STOP="com.hbd.divehubplayer.STOP";
    static final int NOTICE=8;
    final LocalBinder binder=new LocalBinder();
    final ArrayList<MediaItem> queue=new ArrayList<>();
    final Random random=new Random();
    private MediaPlayer player;
    private MediaSession session;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private boolean focused, focusSuspended, ready, wantsPlay, foreground, resumeAfterFocus, ducked;
    boolean shuffle=false, repeat=false;
    int index=-1, videoWidth=0, videoHeight=0;
    private Surface surface;
    String error="";
    private final BroadcastReceiver noisy=new BroadcastReceiver() {
        public void onReceive(Context c,Intent i){pause(false);}
    };
    public final class LocalBinder extends Binder { PlaybackService service(){return PlaybackService.this;} }
    @Override public IBinder onBind(Intent intent){return binder;}
    @Override public void onCreate(){
        super.onCreate();
        audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        AudioAttributes attrs=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs).setOnAudioFocusChangeListener(this::focusChanged).build();
        NotificationManager nm=getSystemService(NotificationManager.class);
        NotificationChannel ch=new NotificationChannel(CHANNEL,"Media playback",NotificationManager.IMPORTANCE_LOW);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC); ch.setSound(null,null); nm.createNotificationChannel(ch);
        session=new MediaSession(this,"Dive Hub Player");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS|MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setSessionActivity(openApp());
        session.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){resume();}
            @Override public void onPause(){pause(false);}
            @Override public void onStop(){stopPlayback();}
            @Override public void onSkipToNext(){skip(1);}
            @Override public void onSkipToPrevious(){previous();}
            @Override public void onSeekTo(long p){seek((int)Math.min(p,Integer.MAX_VALUE));}
        });
        IntentFilter filter=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(noisy,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(noisy,filter);
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent==null){stopSelf();return START_NOT_STICKY;}
        String a=intent.getAction();
        if(START.equals(a)){promote();if(current()==null)stopPlayback();}
        else if(PLAY.equals(a)){resume();}
        else if(PAUSE.equals(a)){pause(false);}
        else if(NEXT.equals(a)){skip(1);}
        else if(PREV.equals(a)){previous();}
        else if(STOP.equals(a)){stopPlayback();}
        return START_NOT_STICKY;
    }
    MediaItem current(){return index>=0&&index<queue.size()?queue.get(index):null;}
    boolean playing(){try{return ready&&player!=null&&wantsPlay&&player.isPlaying();}catch(IllegalStateException ignored){return false;}}
    boolean loading(){return player!=null&&!ready&&error.isEmpty();}
    boolean starting(){return loading()&&wantsPlay;}
    int duration(){if(ready&&player!=null)try{return player.getDuration();}catch(Exception ignored){} MediaItem item=current();return item==null?0:(int)Math.min(item.duration,Integer.MAX_VALUE);}
    int position(){if(ready&&player!=null)try{return player.getCurrentPosition();}catch(Exception ignored){}return 0;}
    void select(List<MediaItem> items,int chosen){
        if(chosen<0||chosen>=items.size())return;
        queue.clear();queue.addAll(items);index=chosen;load();
    }
    private void load(){
        MediaItem item=current();if(item==null)return;
        releasePlayer(); error="";wantsPlay=true;resumeAfterFocus=false;
        try {
            promote();session.setActive(true);
            MediaPlayer p=new MediaPlayer();player=p;
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(item.video?AudioAttributes.CONTENT_TYPE_MOVIE:AudioAttributes.CONTENT_TYPE_MUSIC).build());
            p.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
            p.setDataSource(this,item.uri);
            if(item.video&&surface!=null&&surface.isValid())p.setSurface(surface);
            p.setOnVideoSizeChangedListener((mp,w,h)->{if(player==mp){videoWidth=w;videoHeight=h;}});
            p.setOnPreparedListener(mp->{if(player!=mp)return;ready=true;videoWidth=mp.getVideoWidth();videoHeight=mp.getVideoHeight();if(wantsPlay)startReady();publish();});
            p.setOnCompletionListener(mp->{if(player==mp)completed();});
            p.setOnErrorListener((mp,what,extra)->{if(player==mp)fail("Cannot play this file on this device.");return true;});
            p.prepareAsync();publish();
        }catch(Exception e){fail("Cannot open this file. Check access and format.");}
    }
    void toggle(){if(wantsPlay&&(playing()||loading()))pause(false);else resume();}
    void resume(){
        if(current()==null)return;
        if(player==null){load();return;}
        wantsPlay=true;resumeAfterFocus=false;
        if(ready)startReady();
        publish();
    }
    private void startReady(){
        try{
            promote();
            // A held request is not active focus while a transient loss lasts.
            // An explicit Play/Next requires requesting it again rather than playing over the interruption.
            if(focusSuspended)abandonFocus();
            if(!focused){focused=audio.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;}
            if(!focused){wantsPlay=false;error="Audio is busy. Tap play to try again.";return;}
            error="";float level=ducked?.2f:1f;player.setVolume(level,level);player.start();
        }catch(Exception e){fail("Playback could not start.");}
    }
    void pause(boolean transientLoss){
        wantsPlay=false;resumeAfterFocus=transientLoss;
        if(ready&&player!=null)try{if(player.isPlaying())player.pause();}catch(Exception ignored){}
        if(!transientLoss)abandonFocus();
        publish();
    }
    private void focusChanged(int change){
        // A callback queued before a manual stop must not resume a released player.
        if(!focused)return;
        if(change==AudioManager.AUDIOFOCUS_LOSS){pause(false);}
        else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT){focusSuspended=true;boolean was=wantsPlay||resumeAfterFocus;pause(was);}
        else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK){ducked=true;if(player!=null)try{player.setVolume(.2f,.2f);}catch(Exception ignored){}}
        else if(change==AudioManager.AUDIOFOCUS_GAIN){
            focusSuspended=false;ducked=false;
            if(player!=null)try{player.setVolume(1f,1f);}catch(Exception ignored){}
            if(resumeAfterFocus){resumeAfterFocus=false;resume();}
        }
    }
    private void abandonFocus(){if(focused){audio.abandonAudioFocusRequest(focus);focused=false;}focusSuspended=false;ducked=false;resumeAfterFocus=false;}
    void seek(int millis){
        if(ready&&player!=null)try{player.seekTo(Math.max(0,Math.min(millis,duration())));publish();}catch(IllegalStateException ignored){}
    }
    void previous(){if(PlaybackRules.restartPrevious(position())){seek(0);}else skip(-1);}
    void skip(int direction){
        if(queue.isEmpty())return;
        index=PlaybackRules.nextIndex(index,queue.size(),direction,shuffle,random);
        load();
    }
    private void completed(){
        if(repeat){seek(0);resume();}
        else if(shuffle||index<queue.size()-1){skip(1);}
        else {seek(0);pause(false);}
    }
    void attachSurface(Surface value){
        surface=value;
        if(player!=null&&current()!=null&&current().video)try{player.setSurface(value);}catch(Exception ignored){}
    }
    void detachSurface(Surface expected){if(surface==expected)attachSurface(null);}
    private void fail(String text){error=text;wantsPlay=false;releasePlayer();abandonFocus();publish();}
    private void releasePlayer(){
        MediaPlayer old=player;player=null;ready=false;videoWidth=videoHeight=0;
        if(old!=null)try{old.release();}catch(Exception ignored){}
    }
    void stopPlayback(){
        wantsPlay=false;releasePlayer();abandonFocus();queue.clear();index=-1;error="";session.setActive(false);
        stopForeground(STOP_FOREGROUND_REMOVE);foreground=false;stopSelf();
    }
    private PendingIntent openApp(){
        return PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    private PendingIntent command(String a,int code){
        return PendingIntent.getService(this,code,new Intent(this,PlaybackService.class).setAction(a),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification notification(){
        MediaItem item=current();boolean p=playing()||loading()&&wantsPlay;
        return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_note)
            .setContentTitle(item==null?"Dive Hub Player":item.title).setContentText(item==null?"Preparing playback":item.artist)
            .setContentIntent(openApp()).setOnlyAlertOnce(true).setOngoing(p).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(new Notification.Action.Builder(R.drawable.ic_prev,"Previous",command(PREV,1)).build())
            .addAction(new Notification.Action.Builder(p?R.drawable.ic_pause:R.drawable.ic_play,p?"Pause":"Play",command(p?PAUSE:PLAY,2)).build())
            .addAction(new Notification.Action.Builder(R.drawable.ic_next,"Next",command(NEXT,3)).build())
            .addAction(new Notification.Action.Builder(R.drawable.ic_stop,"Stop",command(STOP,4)).build())
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2))
            .build();
    }
    private void promote(){
        if(!foreground){startForeground(NOTICE,notification());foreground=true;}
    }
    private void publish(){
        MediaItem item=current();
        int state=playing()?PlaybackState.STATE_PLAYING:loading()&&wantsPlay?PlaybackState.STATE_BUFFERING:
            item==null?PlaybackState.STATE_NONE:PlaybackState.STATE_PAUSED;
        long actions=PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_STOP|
            PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS|PlaybackState.ACTION_SEEK_TO;
        session.setPlaybackState(new PlaybackState.Builder().setActions(actions)
            .setState(state,position(),state==PlaybackState.STATE_PLAYING?1f:0f,SystemClock.elapsedRealtime()).build());
        if(item!=null)session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,item.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST,item.artist).putLong(MediaMetadata.METADATA_KEY_DURATION,duration()).build());
        if(foreground)getSystemService(NotificationManager.class).notify(NOTICE,notification());
    }
    @Override public void onDestroy(){
        unregisterReceiver(noisy);releasePlayer();abandonFocus();session.setActive(false);session.release();super.onDestroy();
    }
}
