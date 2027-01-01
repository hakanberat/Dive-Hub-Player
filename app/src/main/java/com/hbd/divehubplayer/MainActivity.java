package com.hbd.divehubplayer;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ActivityInfo;
import android.media.MediaMetadataRetriever;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.MediaStore;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    private static final int BG=0xff101923,PANEL=0xff243343,SURFACE=0xff35495a,LINE=0xff536c7d,LIME=0xffa4ef68,
        WHITE=0xffeceff5,MUTED=0xffb0b4c3,DARK=0xff11141b,GOLD=0xffe8c680,LCD=0xff080f12,BLUE=0xff1a3e45;
    private static final int MEDIA_REQUEST=10;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ArrayList<MediaItem> music=new ArrayList<>(),videos=new ArrayList<>(),visible=new ArrayList<>();
    private boolean videoTab, bound, seeking, fullscreen, scanning, requested, destroyed, initial=true;
    private boolean scanPending;
    private String musicIssue="",videoIssue="";
    private PlaybackService service;
    private LinearLayout root,header,deck,browser,tabs,toolbar,artRow,videoControls,optionsRow;
    private TextView findButton,optionsButton;
    private FrameLayout visual;
    private TextureView texture;
    private Surface surface;
    private Surface inlineSurface, fullSurface;
    private FrameLayout shell,fullPage,fullOverlay;
    private TextureView fullTexture;
    private TextView fullTitle,fullElapsed,fullTotal,fullToggle;
    private SeekBar fullSeek;
    private boolean fullSeeking, overlayShown, lastFullPlaying;
    private int restoreOrientation=ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, appliedOrientation=ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
    private int displayVideoWidth,displayVideoHeight;
    private final Runnable hideControls=()->{if(fullscreen&&!fullSeeking&&service!=null&&service.playing())showControls(false);};
    private RecordView record;
    private TextView title,subtitle,elapsed,total,count,musicTab,shuffle,repeat,expand,status,stop;
    private ImageButton play,pause;
    private SeekBar volume;
    private android.media.AudioManager audio;
    private SeekBar seek;
    private EditText search;
    private ListView list;
    private MediaAdapter adapter;
    private String currentKey="";
    private boolean lastPlaying,lastVideo;
    private final ServiceConnection connection=new ServiceConnection(){
        public void onServiceConnected(ComponentName n,IBinder b){service=((PlaybackService.LocalBinder)b).service();bound=true;if(surface!=null)service.attachSurface(surface);refreshPlayer();}
        public void onServiceDisconnected(ComponentName n){bound=false;service=null;}
    };
    private final Runnable tick=new Runnable(){public void run(){if(!destroyed){refreshPlayer();ui.postDelayed(this,350);}}};
    private final Runnable scanLater=()->scan();
    private final ContentObserver observer=new ContentObserver(ui){@Override public void onChange(boolean self){if(!destroyed){ui.removeCallbacks(scanLater);ui.postDelayed(scanLater,450);}}};

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        audio=(android.media.AudioManager)getSystemService(AUDIO_SERVICE);setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        if(b!=null)videoTab=b.getBoolean("videoTab");
        build();
        bindService(new Intent(this,PlaybackService.class),connection,Context.BIND_AUTO_CREATE);
        try{getContentResolver().registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,true,observer);
            getContentResolver().registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,true,observer);}catch(Exception ignored){}
        ui.post(tick);
    }
    @Override public void onResume(){
        super.onResume();
        if(initial){initial=false;if(!hasAudio()||!hasVideo()){requestMedia();return;}}
        scan();
    }
    @Override public void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putBoolean("videoTab",videoTab);}
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);layoutVisual();fitVideo();}
    @Override public void onDestroy(){
        destroyed=true;ui.removeCallbacksAndMessages(null);worker.shutdownNow();
        try{getContentResolver().unregisterContentObserver(observer);}catch(Exception ignored){}
        if(service!=null)service.detachSurface(surface);
        if(inlineSurface!=null)inlineSurface.release();if(fullSurface!=null)fullSurface.release();inlineSurface=fullSurface=surface=null;
        try{unbindService(connection);}catch(Exception ignored){}
        super.onDestroy();
    }
    private boolean granted(String p){return checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;}
    private boolean hasAudio(){return granted(Build.VERSION.SDK_INT>=33?"android.permission.READ_MEDIA_AUDIO":Manifest.permission.READ_EXTERNAL_STORAGE);}
    private boolean hasVideo(){return granted(Build.VERSION.SDK_INT>=33?"android.permission.READ_MEDIA_VIDEO":Manifest.permission.READ_EXTERNAL_STORAGE)||
        Build.VERSION.SDK_INT>=34&&granted("android.permission.READ_MEDIA_VISUAL_USER_SELECTED");}
    private void requestMedia(){
        ArrayList<String> permissions=new ArrayList<>();
        if(Build.VERSION.SDK_INT>=33){
            if(!hasAudio())permissions.add("android.permission.READ_MEDIA_AUDIO");
            if(!granted("android.permission.READ_MEDIA_VIDEO"))permissions.add("android.permission.READ_MEDIA_VIDEO");
            if(Build.VERSION.SDK_INT>=34)permissions.add("android.permission.READ_MEDIA_VISUAL_USER_SELECTED");
        }else if(!hasAudio())permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        if(permissions.isEmpty()){scan();return;}
        requested=true;requestPermissions(permissions.toArray(new String[0]),MEDIA_REQUEST);
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] result){super.onRequestPermissionsResult(code,p,result);if(code==MEDIA_REQUEST){requested=false;scan();}}
    private void scan(){
        if(destroyed||requested)return;
        // Merge repeated MediaStore notifications while a scan is already running.
        if(scanning){scanPending=true;return;}
        scanPending=false;
        final boolean audio=hasAudio(), video=hasVideo();
        scanning=true;filter();
        worker.execute(()->{
            ArrayList<MediaItem> a=new ArrayList<>(),v=new ArrayList<>();String aFailure="",vFailure="";
            try{if(audio)a=MediaLibrary.scan(getContentResolver(),false);}catch(Exception e){aFailure="Music access unavailable. Tap ACCESS.";}
            try{if(video)v=MediaLibrary.scan(getContentResolver(),true);}catch(Exception e){vFailure="Video access unavailable. Tap ACCESS.";}
            final ArrayList<MediaItem> aa=a,vv=v;final String ai=aFailure,vi=vFailure;
            ui.post(()->{
                if(destroyed)return;
                scanning=false;musicIssue=ai;videoIssue=vi;music.clear();music.addAll(aa);videos.clear();videos.addAll(vv);
                // At most one follow-up scan is queued, using the current permissions.
                if(scanPending&&!requested)scan();else filter();
            });
        });
    }
    private int dp(float d){return (int)(d*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable shape(int color,int radius,int border){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));if(border!=0)g.setStroke(dp(1),border);return g;}
    private android.graphics.drawable.Drawable bevel(int[] colors,int highlight,int shadow){
        GradientDrawable outer=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{highlight,shadow});outer.setCornerRadius(dp(2));
        GradientDrawable inner=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,colors);inner.setCornerRadius(dp(1));
        android.graphics.drawable.LayerDrawable layered=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{outer,inner});
        layered.setLayerInset(1,dp(2),dp(2),dp(2),dp(2));return layered;
    }
    private android.graphics.drawable.Drawable metal(){return bevel(new int[]{0xff3b5062,0xff22313f,0xff17232d},0xff76909e,0xff080f18);}
    private android.graphics.drawable.Drawable silver(boolean active){
        int[] normal=active?new int[]{0xffd4dda8,0xff888d66,0xffe6e9c2}:new int[]{0xffedf0f3,0xffaab1bb,0xff818996,0xffd8dde3};
        android.graphics.drawable.StateListDrawable d=new android.graphics.drawable.StateListDrawable();
        d.addState(new int[]{android.R.attr.state_pressed},bevel(new int[]{0xff858d9a,0xffc7cdd5},0xff343b48,0xffe9edf4));
        d.addState(new int[]{android.R.attr.state_activated},bevel(new int[]{0xffc5f3d9,0xff71c8b7,0xffcceee0},0xffe1f8ed,0xff102f35));
        d.addState(new int[]{},bevel(normal,0xfff5f6ef,0xff080a12));return d;
    }
    private LinearLayout titleBar(String title){
        LinearLayout bar=horizontal();bar.setPadding(dp(6),0,dp(6),0);bar.setBackground(bevel(new int[]{0xff162632,0xff2b4654,0xff14212c},0xff6c8995,0xff080f18));
        View left=new View(this),right=new View(this);
        GradientDrawable line=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff887542,0xfff1de93,0xff9b8650});
        left.setBackground(line);right.setBackground(line.getConstantState().newDrawable());
        bar.addView(left,new LinearLayout.LayoutParams(0,dp(5),1));TextView t=mono(title,13,GOLD);t.setGravity(Gravity.CENTER);t.setPadding(dp(8),0,dp(8),0);bar.addView(t,lp(-2,25));bar.addView(right,new LinearLayout.LayoutParams(0,dp(5),1));return bar;
    }
    private TextView text(String s,float size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER_VERTICAL);t.setIncludeFontPadding(true);return t;}
    private TextView mono(String s,float size,int color){TextView t=text(s,size,color);t.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);return t;}
    private TextView chip(String t,Runnable action){TextView b=mono(t,11,DARK);b.setGravity(Gravity.CENTER);b.setPadding(dp(5),0,dp(5),0);b.setBackground(silver(false));b.setOnClickListener(v->action.run());return b;}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));}
    private void spacer(LinearLayout l,int d){View v=new View(this);l.addView(v,l.getOrientation()==LinearLayout.VERTICAL?lp(-1,d):lp(d,1));}
    private void build(){
        shell=new FrameLayout(this);shell.setBackgroundColor(Color.BLACK);root=vertical();root.setBackgroundColor(BG);root.setPadding(dp(7),dp(5),dp(7),dp(6));
        root.setOnApplyWindowInsetsListener((v,insets)->{
            if(Build.VERSION.SDK_INT>=35){android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());root.setPadding(dp(7)+a.left,dp(5)+a.top,dp(7)+a.right,dp(6)+a.bottom);}
            return insets;
        });
        shell.addView(root,new FrameLayout.LayoutParams(-1,-1));setContentView(shell);root.requestApplyInsets();
        deck=vertical();deck.setBackground(metal());deck.setPadding(dp(7),dp(4),dp(7),dp(6));root.addView(deck,lp(-1,-2));
        header=horizontal();LinearLayout bar=titleBar("DIVE HUB PLAYER");header.addView(bar,new LinearLayout.LayoutParams(0,dp(30),1));spacer(header,5);
        optionsButton=chip("VOL / MIX",()->{
            boolean open=optionsRow.getVisibility()!=View.VISIBLE;optionsRow.setVisibility(open?View.VISIBLE:View.GONE);optionsButton.setText(open?"HIDE MIX":"VOL / MIX");
        });header.addView(optionsButton,lp(91,36));deck.addView(header);spacer(deck,4);
        videoControls=horizontal();TextView label=mono("●  VIDEO",10,GOLD);videoControls.addView(label,new LinearLayout.LayoutParams(0,dp(28),1));
        expand=chip("FULLSCREEN",()->setFullscreen(!fullscreen));videoControls.addView(expand,lp(106,36));videoControls.setVisibility(View.GONE);deck.addView(videoControls);
        artRow=horizontal();visual=new FrameLayout(this);visual.setBackground(bevel(new int[]{LCD,LCD},0xff090b12,0xff798096));visual.setClipToOutline(true);
        record=new RecordView();visual.addView(record,new FrameLayout.LayoutParams(-1,-1));
        texture=new TextureView(this);visual.addView(texture,new FrameLayout.LayoutParams(-1,-1));texture.setVisibility(View.GONE);
        bindTexture(texture,false);
        texture.setOnClickListener(v->setFullscreen(true));
        artRow.setBackground(bevel(new int[]{LCD,LCD},0xff080a0e,0xff707689));artRow.setPadding(dp(5),dp(3),dp(5),dp(3));
        artRow.addView(visual,lp(108,55));spacer(artRow,8);
        LinearLayout titles=vertical();title=mono("SELECT A TRACK",15,LIME);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);
        subtitle=mono("LOCAL LIBRARY",10,0xff87a478);subtitle.setMaxLines(1);subtitle.setEllipsize(TextUtils.TruncateAt.END);titles.addView(title);spacer(titles,3);titles.addView(subtitle);
        artRow.addView(titles,new LinearLayout.LayoutParams(0,-2,1));deck.addView(artRow,lp(-1,-2));
        spacer(deck,2);
        LinearLayout timing=horizontal();elapsed=mono("00:00",12,LIME);total=mono("00:00",12,MUTED);total.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
        timing.addView(elapsed,lp(45,28));
        seek=new SeekBar(this);seek.setMax(1);seek.setPadding(0,0,0,0);seek.setProgressTintList(ColorStateList.valueOf(GOLD));seek.setThumbTintList(ColorStateList.valueOf(0xffd6dbe0));seek.setProgressBackgroundTintList(ColorStateList.valueOf(0xff0a0c15));timing.addView(seek,new LinearLayout.LayoutParams(0,dp(32),1));timing.addView(total,lp(48,28));deck.addView(timing);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar s){seeking=true;}
            public void onStopTrackingTouch(SeekBar s){if(service!=null)service.seek(s.getProgress());seeking=false;}
            public void onProgressChanged(SeekBar s,int progress,boolean user){if(user)elapsed.setText(MediaItem.time(progress));if(service!=null&&PlaybackRules.seekImmediately(user,seeking))service.seek(progress);}
        });
        optionsRow=horizontal();LinearLayout volrow=optionsRow;TextView volLabel=mono("VOL",10,GOLD);volrow.addView(volLabel,lp(34,30));
        volume=new SeekBar(this);volume.setMax(audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC));volume.setProgress(audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC));
        volume.setPadding(dp(5),0,dp(5),0);volume.setProgressTintList(ColorStateList.valueOf(0xffe5a84f));volume.setThumbTintList(ColorStateList.valueOf(0xffd9dde1));volume.setProgressBackgroundTintList(ColorStateList.valueOf(0xff0c0e18));
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int val,boolean user){if(user)try{audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC,val,0);}catch(Exception ignored){}}});
        volrow.addView(volume,new LinearLayout.LayoutParams(0,dp(32),1));
        shuffle=chip("SHUFFLE",()->{if(service!=null){service.shuffle=!service.shuffle;refreshPlayer();}});volrow.addView(shuffle,lp(82,36));spacer(volrow,4);
        repeat=chip("REPEAT",()->{if(service!=null){service.repeat=!service.repeat;refreshPlayer();}});volrow.addView(repeat,lp(73,36));deck.addView(volrow);optionsRow.setVisibility(View.GONE);
        spacer(deck,3);
        // Full-width, separated, classic transport buttons (all at least 48dp high).
        LinearLayout transport=horizontal();transport.setGravity(Gravity.CENTER);
        transport.addView(icon(R.drawable.ic_prev,"Previous",()->{if(service!=null)service.previous();},false),new LinearLayout.LayoutParams(0,dp(52),1));spacer(transport,5);
        play=icon(R.drawable.ic_play,"Play",()->{if(service!=null&&service.current()!=null)service.resume();else if(!visible.isEmpty())start(0);},true);transport.addView(play,new LinearLayout.LayoutParams(0,dp(52),1));spacer(transport,5);
        pause=icon(R.drawable.ic_pause,"Pause",()->{if(service!=null)service.pause(false);},false);transport.addView(pause,new LinearLayout.LayoutParams(0,dp(52),1));spacer(transport,5);
        transport.addView(icon(R.drawable.ic_stop,"Stop",()->{if(service!=null)service.stopPlayback();refreshPlayer();},false),new LinearLayout.LayoutParams(0,dp(52),1));spacer(transport,5);
        transport.addView(icon(R.drawable.ic_next,"Next",()->{if(service!=null)service.skip(1);},false),new LinearLayout.LayoutParams(0,dp(52),1));deck.addView(transport);
        spacer(root,6);
        browser=vertical();browser.setBackground(metal());browser.setPadding(dp(7),dp(5),dp(7),dp(6));root.addView(browser,new LinearLayout.LayoutParams(-1,0,1));
        tabs=horizontal();musicTab=tab("Music",false);videoTabView=tab("Video",true);
        tabs.addView(musicTab,new LinearLayout.LayoutParams(0,dp(45),1));spacer(tabs,5);
        tabs.addView(videoTabView,new LinearLayout.LayoutParams(0,dp(45),1));spacer(tabs,5);
        findButton=chip("FIND",()->toggleSearch());tabs.addView(findButton,lp(65,45));browser.addView(tabs);
        spacer(browser,5);
        toolbar=horizontal();search=new EditText(this);search.setSingleLine(true);search.setTextSize(14);search.setTextColor(LIME);search.setHintTextColor(MUTED);search.setHint("Search library");search.setBackground(bevel(new int[]{LCD,LCD},0xff090a12,0xff6d7487));search.setPadding(dp(11),0,dp(11),0);
        toolbar.addView(search,new LinearLayout.LayoutParams(0,dp(42),1));browser.addView(toolbar);toolbar.setVisibility(View.GONE);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int c,int a){}public void onTextChanged(CharSequence s,int start,int before,int c){filter();}public void afterTextChanged(Editable e){}});
        list=new ListView(this);list.setBackground(shape(LCD,1,0xff727788));list.setDividerHeight(dp(1));list.setDivider(new android.graphics.drawable.ColorDrawable(0xff22363b));list.setCacheColorHint(Color.TRANSPARENT);list.setFastScrollEnabled(true);
        adapter=new MediaAdapter();list.setAdapter(adapter);list.setOnItemClickListener((parent,v,pos,id)->start(pos));browser.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        spacer(browser,5);
        LinearLayout bottom=horizontal();count=mono("0 FILES",11,GOLD);bottom.addView(count,new LinearLayout.LayoutParams(0,dp(40),1));
        bottom.addView(chip("SCAN",()->scan()),lp(69,40));spacer(bottom,5);
        bottom.addView(chip("ACCESS",()->requestMedia()),lp(82,40));browser.addView(bottom);
        status=mono("OFFLINE • DEVICE LIBRARY",10,MUTED);status.setPadding(dp(3),0,dp(3),0);status.setMaxLines(2);browser.addView(status,lp(-1,-2));
        buildFullscreen();filter();layoutVisual();
    }
    private void toggleSearch(){
        boolean open=toolbar.getVisibility()!=View.VISIBLE;
        toolbar.setVisibility(open?View.VISIBLE:View.GONE);findButton.setText(open?"CLOSE":"FIND");
        android.view.inputmethod.InputMethodManager ime=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
        if(open){search.requestFocus();search.post(()->ime.showSoftInput(search,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT));}
        else {ime.hideSoftInputFromWindow(search.getWindowToken(),0);search.setText("");search.clearFocus();}
    }
    private TextView videoTabView;
    private TextView tab(String name,boolean v){TextView t=text(name,16,WHITE);t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);t.setGravity(Gravity.CENTER);t.setOnClickListener(x->{videoTab=v;search.setText("");filter();});return t;}
    private ImageButton icon(int drawable,String desc,Runnable action,boolean main){ImageButton b=new ImageButton(this);b.setImageResource(drawable);b.setContentDescription(desc);b.setColorFilter(DARK);b.setBackground(silver(main));b.setScaleType(ImageView.ScaleType.FIT_CENTER);b.setPadding(dp(13),dp(12),dp(13),dp(12));b.setOnClickListener(v->action.run());return b;}
    private void filter(){
        if(adapter==null)return;
        String q=search.getText().toString();visible.clear();for(MediaItem i:(videoTab?videos:music))if(i.matches(q))visible.add(i);
        musicTab.setText("Music  "+music.size());videoTabView.setText("Video  "+videos.size());
        musicTab.setBackground(videoTab?silver(false):bevel(new int[]{0xff24565b,0xff1a353f},0xff9edbce,0xff08151d));musicTab.setTextColor(videoTab?DARK:WHITE);
        videoTabView.setBackground(!videoTab?silver(false):bevel(new int[]{0xff24565b,0xff1a353f},0xff9edbce,0xff08151d));videoTabView.setTextColor(!videoTab?DARK:WHITE);
        count.setText(scanning?"SCANNING":visible.size()+" FILES");adapter.notifyDataSetChanged();
        updateLibraryStatus();
    }
    private void updateLibraryStatus(){
        status.setText(PlaybackRules.libraryStatus(videoTab?hasVideo():hasAudio(),scanning,visible.size(),search.getText().toString(),videoTab?videoIssue:musicIssue));
    }
    private void start(int pos){
        if(service==null||pos<0||pos>=visible.size())return;
        try{
            startForegroundService(new Intent(this,PlaybackService.class).setAction(PlaybackService.START));
            service.select(new ArrayList<>(visible),pos);refreshPlayer();adapter.notifyDataSetChanged();
        }catch(Exception e){Toast.makeText(this,"Could not start playback.",Toast.LENGTH_LONG).show();}
    }
    private void refreshPlayer(){
        if(service==null)return;MediaItem i=service.current();String key=i==null?"":i.uri.toString();boolean p=service.playing(),video=i!=null&&i.video;
        if(!Objects.equals(currentKey,key)||lastVideo!=video){
            currentKey=key;lastVideo=video;title.setText(i==null?"Choose a track":i.title);subtitle.setText(i==null?"Music & video on your device":i.artist+"  •  "+i.detail);
            displayVideoWidth=displayVideoHeight=0;if(video){readVideoShape(i);fullTitle.setText(i.title);}
            texture.setVisibility(video?View.VISIBLE:View.GONE);record.setVisibility(video?View.GONE:View.VISIBLE);videoControls.setVisibility(video?View.VISIBLE:View.GONE);
            if(!video&&fullscreen)setFullscreen(false);layoutVisual();adapter.notifyDataSetChanged();
        }
        boolean active=p||service.starting();play.setActivated(active);pause.setActivated(!active&&i!=null&&!service.loading());
        if(!seeking){seek.setMax(Math.max(1,service.duration()));seek.setProgress(service.position());elapsed.setText(MediaItem.time(service.position()));}
        total.setText(MediaItem.time(service.duration()));
        shuffle.setText(service.shuffle?"■ SHUFFLE":"□ SHUFFLE");repeat.setText(service.repeat?"■ REPEAT":"□ REPEAT");shuffle.setTextColor(DARK);repeat.setTextColor(DARK);
        if(!volume.isPressed())volume.setProgress(audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC));
        if(!service.error.isEmpty())status.setText(service.error);
        else if(i!=null)status.setText(service.starting()?"BUFFERING":p?(video?"VIDEO • PLAYING":"MUSIC • PLAYING"):"PAUSED");
        else updateLibraryStatus();
        if(p!=lastPlaying){lastPlaying=p;record.invalidate();}
        if(p&&video)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if(!video)record.invalidate();
        if(video){fitVideo();if(fullscreen){orientVideo();refreshFullscreen();}}
    }
    private void bindTexture(TextureView view,boolean full){
        view.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
            public void onSurfaceTextureAvailable(SurfaceTexture st,int w,int h){
                Surface next=new Surface(st);
                if(full){if(fullSurface!=null)fullSurface.release();fullSurface=next;}
                else {if(inlineSurface!=null)inlineSurface.release();inlineSurface=next;}
                if(full==fullscreen)attachActiveSurface();
                fitVideo();
            }
            public void onSurfaceTextureSizeChanged(SurfaceTexture st,int w,int h){fitVideo();}
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st){
                Surface old=full?fullSurface:inlineSurface;
                if(full)fullSurface=null;else inlineSurface=null;
                if(surface==old)attachActiveSurface();
                if(old!=null)old.release();return true;
            }
            public void onSurfaceTextureUpdated(SurfaceTexture st){}
        });
    }
    private void attachActiveSurface(){
        surface=fullscreen?fullSurface:inlineSurface;
        if(service!=null)service.attachSurface(surface!=null&&surface.isValid()?surface:null);
    }
    private void readVideoShape(MediaItem item){
        final String key=item.uri.toString();
        worker.execute(()->{
            int w=0,h=0,rotation=0;
            MediaMetadataRetriever r=new MediaMetadataRetriever();
            try{
                r.setDataSource(this,item.uri);
                w=Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                h=Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                String value=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                if(value!=null)rotation=Integer.parseInt(value);
            }catch(Exception ignored){}finally{try{r.release();}catch(Exception ignored){}}
            final int width=PlaybackRules.displayWidth(w,h,rotation),height=PlaybackRules.displayHeight(w,h,rotation);
            ui.post(()->{if(!destroyed&&key.equals(currentKey)){displayVideoWidth=width;displayVideoHeight=height;fitVideo();if(fullscreen)orientVideo();}});
        });
    }
    private int videoW(){return displayVideoWidth>0?displayVideoWidth:service==null?0:service.videoWidth;}
    private int videoH(){return displayVideoHeight>0?displayVideoHeight:service==null?0:service.videoHeight;}
    private void fitVideo(){
        TextureView view=fullscreen?fullTexture:texture;
        if(view==null||view.getWidth()==0||view.getHeight()==0||videoW()<=0||videoH()<=0)return;
        float w=view.getWidth(),h=view.getHeight();
        Matrix m=new Matrix();m.setScale(PlaybackRules.fitX(w,h,videoW(),videoH()),PlaybackRules.fitY(w,h,videoW(),videoH()),w/2,h/2);view.setTransform(m);
    }
    private void orientVideo(){
        int orientation=PlaybackRules.videoOrientation(videoW(),videoH());
        if(!fullscreen||orientation==0)return;
        int target=orientation>0?ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE:ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT;
        if(appliedOrientation!=target){appliedOrientation=target;setRequestedOrientation(target);}
    }
    private TextView overlayButton(String text,String desc,Runnable action){
        TextView b=mono(text,14,WHITE);b.setGravity(Gravity.CENTER);b.setBackground(shape(0xd52b3c48,26,0x997d9aa6));b.setContentDescription(desc);b.setOnClickListener(v->{action.run();if(fullscreen)showControls(true);});return b;
    }
    private void buildFullscreen(){
        fullPage=new FrameLayout(this);fullPage.setBackgroundColor(Color.BLACK);shell.addView(fullPage,new FrameLayout.LayoutParams(-1,-1));fullPage.setVisibility(View.GONE);
        fullTexture=new TextureView(this);fullPage.addView(fullTexture,new FrameLayout.LayoutParams(-1,-1));bindTexture(fullTexture,true);
        fullTexture.setOnClickListener(v->showControls(!overlayShown));fullTexture.setContentDescription("Video; tap to show controls");
        fullOverlay=new FrameLayout(this);fullPage.addView(fullOverlay,new FrameLayout.LayoutParams(-1,-1));
        fullOverlay.setOnClickListener(v->showControls(false));
        fullOverlay.setOnApplyWindowInsetsListener((v,insets)->{
            int left=0,top=0,right=0,bottom=0;
            if(Build.VERSION.SDK_INT>=30){android.graphics.Insets a=insets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout());left=a.left;top=a.top;right=a.right;bottom=a.bottom;}
            else if(Build.VERSION.SDK_INT>=28&&insets.getDisplayCutout()!=null){android.view.DisplayCutout d=insets.getDisplayCutout();left=d.getSafeInsetLeft();top=d.getSafeInsetTop();right=d.getSafeInsetRight();bottom=d.getSafeInsetBottom();}
            fullOverlay.setPadding(left,top,right,bottom);return insets;
        });
        LinearLayout top=horizontal();top.setPadding(dp(16),dp(10),dp(12),dp(12));
        top.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xe6000000,0x00000000}));
        fullTitle=text("Video",15,WHITE);fullTitle.setMaxLines(1);fullTitle.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(fullTitle,new LinearLayout.LayoutParams(0,dp(48),1));spacer(top,8);
        top.addView(overlayButton("✕","Exit full screen",()->setFullscreen(false)),lp(48,48));
        fullOverlay.addView(top,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
        LinearLayout middle=horizontal();middle.setGravity(Gravity.CENTER);middle.setPadding(dp(4),0,dp(4),0);
        middle.addView(overlayButton("−10","Rewind 10 seconds",()->{if(service!=null)service.seek(PlaybackRules.relativeSeek(service.position(),service.duration(),-10000));}),lp(48,48));spacer(middle,6);
        fullToggle=overlayButton("Ⅱ","Pause",()->{if(service!=null)service.toggle();});fullToggle.setTextSize(25);middle.addView(fullToggle,lp(64,64));spacer(middle,6);
        middle.addView(overlayButton("+10","Forward 10 seconds",()->{if(service!=null)service.seek(PlaybackRules.relativeSeek(service.position(),service.duration(),10000));}),lp(48,48));spacer(middle,6);
        middle.addView(overlayButton("■","Stop",()->{if(service!=null)service.stopPlayback();refreshPlayer();}),lp(48,48));
        fullOverlay.addView(middle,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
        LinearLayout bottom=vertical();bottom.setPadding(dp(16),dp(10),dp(16),dp(14));
        bottom.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x00000000,0xe6000000}));
        LinearLayout line=horizontal();fullElapsed=mono("00:00",12,WHITE);fullTotal=mono("00:00",12,WHITE);fullTotal.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
        line.addView(fullElapsed,new LinearLayout.LayoutParams(0,dp(32),1));
        line.addView(overlayButton("◀◀","Previous video",()->{if(service!=null)service.previous();}),lp(48,40));spacer(line,6);
        line.addView(overlayButton("▶▶","Next video",()->{if(service!=null)service.skip(1);}),lp(48,40));
        line.addView(fullTotal,new LinearLayout.LayoutParams(0,dp(32),1));bottom.addView(line);
        fullSeek=new SeekBar(this);fullSeek.setMax(1);fullSeek.setProgressTintList(ColorStateList.valueOf(0xff9be3da));fullSeek.setThumbTintList(ColorStateList.valueOf(WHITE));fullSeek.setProgressBackgroundTintList(ColorStateList.valueOf(0xff657681));
        fullSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar s){fullSeeking=true;ui.removeCallbacks(hideControls);}
            public void onStopTrackingTouch(SeekBar s){if(service!=null)service.seek(s.getProgress());fullSeeking=false;showControls(true);}
            public void onProgressChanged(SeekBar s,int progress,boolean user){if(user)fullElapsed.setText(MediaItem.time(progress));if(service!=null&&PlaybackRules.seekImmediately(user,fullSeeking))service.seek(progress);}
        });bottom.addView(fullSeek,lp(-1,46));fullOverlay.addView(bottom,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
    }
    private void showControls(boolean show){
        overlayShown=show;fullOverlay.setVisibility(show?View.VISIBLE:View.GONE);ui.removeCallbacks(hideControls);
        if(show&&fullscreen&&!fullSeeking&&service!=null&&service.playing())ui.postDelayed(hideControls,3500);
    }
    private void refreshFullscreen(){
        boolean playing=service.playing()||service.starting();
        fullToggle.setText(playing?"Ⅱ":"▶");fullToggle.setContentDescription(playing?"Pause":"Play");
        if(!fullSeeking){fullSeek.setMax(Math.max(1,service.duration()));fullSeek.setProgress(service.position());fullElapsed.setText(MediaItem.time(service.position()));}
        fullTotal.setText(MediaItem.time(service.duration()));
        if(playing!=lastFullPlaying){lastFullPlaying=playing;showControls(true);}
    }
    private void layoutVisual(){
        if(artRow==null)return;
        LinearLayout.LayoutParams a=(LinearLayout.LayoutParams)visual.getLayoutParams();
        if(lastVideo){
            artRow.setOrientation(LinearLayout.VERTICAL);artRow.setGravity(Gravity.START);
            a.width=-1;a.height=dp(getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE?100:156);a.weight=0;
            LinearLayout.LayoutParams t=(LinearLayout.LayoutParams)artRow.getChildAt(2).getLayoutParams();t.width=-1;t.height=-2;t.weight=0;artRow.getChildAt(2).setLayoutParams(t);
            artRow.getChildAt(1).setVisibility(View.GONE);
        }else{
            artRow.setOrientation(LinearLayout.HORIZONTAL);artRow.setGravity(Gravity.CENTER_VERTICAL);a.width=dp(108);a.height=dp(55);a.weight=0;
            LinearLayout.LayoutParams t=(LinearLayout.LayoutParams)artRow.getChildAt(2).getLayoutParams();t.width=0;t.height=-2;t.weight=1;artRow.getChildAt(2).setLayoutParams(t);artRow.getChildAt(1).setVisibility(View.VISIBLE);
        }
        visual.setLayoutParams(a);
        LinearLayout.LayoutParams ar=(LinearLayout.LayoutParams)artRow.getLayoutParams();ar.width=-1;ar.height=-2;ar.weight=0;artRow.setLayoutParams(ar);
        LinearLayout.LayoutParams de=(LinearLayout.LayoutParams)deck.getLayoutParams();de.height=-2;de.weight=0;deck.setLayoutParams(de);
    }
    private void setFullscreen(boolean full){
        if(full==fullscreen||full&&!lastVideo)return;
        if(full){restoreOrientation=getRequestedOrientation();appliedOrientation=ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;optionsRow.setVisibility(View.GONE);optionsButton.setText("VOL / MIX");}
        fullscreen=full;
        if(full){fullPage.setKeepScreenOn(true);}else fullPage.setKeepScreenOn(false);
        if(Build.VERSION.SDK_INT>=30){
            WindowInsetsController c=getWindow().getInsetsController();
            if(c!=null){if(full){c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);c.hide(WindowInsets.Type.systemBars());}else c.show(WindowInsets.Type.systemBars());}
        }else getWindow().getDecorView().setSystemUiVisibility(full?View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY:0);
        root.setVisibility(full?View.GONE:View.VISIBLE);fullPage.setVisibility(full?View.VISIBLE:View.GONE);attachActiveSurface();
        if(full){fullPage.requestApplyInsets();orientVideo();showControls(true);refreshFullscreen();}
        else{ui.removeCallbacks(hideControls);fullSeeking=false;showControls(false);setRequestedOrientation(restoreOrientation);root.requestApplyInsets();}
        layoutVisual();fitVideo();
    }
    @Override public void onBackPressed(){if(fullscreen)setFullscreen(false);else if(toolbar.getVisibility()==View.VISIBLE)toggleSearch();else super.onBackPressed();}
    private class MediaAdapter extends BaseAdapter {
        public int getCount(){return visible.size();}
        public Object getItem(int i){return visible.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int pos,View recycled,android.view.ViewGroup parent){
            MediaItem item=visible.get(pos);LinearLayout row=horizontal();row.setPadding(dp(10),dp(12),dp(10),dp(12));boolean selected=item.uri.toString().equals(currentKey);
            row.setBackgroundColor(selected?BLUE:pos%2==0?LCD:0xff0d171a);
            View accent=new View(MainActivity.this);accent.setBackgroundColor(selected?0xff75e0cc:0xff29404a);row.addView(accent,lp(3,38));spacer(row,5);
            TextView mark=mono(selected?"▶":String.format(Locale.US,"%02d.",pos+1),12,LIME);
            mark.setGravity(Gravity.CENTER);mark.setBackgroundColor(Color.TRANSPARENT);row.addView(mark,lp(30,40));spacer(row,8);
            LinearLayout lines=vertical();TextView n=mono(item.title,14,LIME);n.setMaxLines(2);n.setEllipsize(TextUtils.TruncateAt.END);n.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);lines.addView(n);
            TextView d=mono(item.artist+" • "+item.detail,11,selected?0xffd6f4ce:0xff8ba79e);d.setMaxLines(1);d.setEllipsize(TextUtils.TruncateAt.END);lines.addView(d);row.addView(lines,new LinearLayout.LayoutParams(0,-2,1));
            TextView dur=mono(MediaItem.time(item.duration),12,LIME);dur.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);row.addView(dur,lp(52,40));return row;
        }
    }
    // Actual elapsed time, not a decorative or simulated spectrum / equalizer.
    private class RecordView extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final int[] digits={0x3f,0x06,0x5b,0x4f,0x66,0x6d,0x7d,0x07,0x7f,0x6f};
        RecordView(){super(MainActivity.this);setContentDescription("Digital elapsed time");}
        protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight();c.drawColor(LCD);
            String time=MediaItem.time(service==null?0:service.position());
            float units=0;for(int i=0;i<time.length();i++)units+=time.charAt(i)==':'?7:19;
            float scale=Math.min((w-dp(10))/units,(h-dp(23))/30f);
            c.save();c.translate((w-units*scale)/2,dp(8));c.scale(scale,scale);
            float x=0;
            for(int i=0;i<time.length();i++){
                char ch=time.charAt(i);
                if(ch==':'){p.setColor(LIME);c.drawRect(x+2,9,x+5,12,p);c.drawRect(x+2,20,x+5,23,p);x+=7;continue;}
                int bits=digits[ch-'0'];float[][] seg={{3,0,15,3},{14,3,17,14},{14,17,17,28},{3,27,15,30},{1,17,4,28},{1,3,4,14},{3,13.5f,15,16.5f}};
                for(int j=0;j<7;j++){p.setColor((bits&(1<<j))!=0?LIME:0xff15351a);float[] a=seg[j];c.drawRect(x+a[0],a[1],x+a[2],a[3],p);}x+=19;
            }
            c.restore();p.setTypeface(Typeface.MONOSPACE);p.setTextSize(dp(9));p.setColor(lastPlaying?LIME:0xff739b65);p.setTextAlign(Paint.Align.CENTER);c.drawText(lastPlaying?"▶ PLAY":"Ⅱ READY",w/2,h-dp(6),p);
        }
    }
}
