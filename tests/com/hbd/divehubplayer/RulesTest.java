package com.hbd.divehubplayer;
import java.util.Random;
public final class RulesTest {
    private static int total;
    private static void test(boolean cond){total++;if(!cond)throw new AssertionError("Check "+total);}
    public static void main(String[] args) {
        Random r=new Random(123);
        test(PlaybackRules.nextIndex(0,0,1,false,r)==-1);
        for(int size=1;size<=30;size++){
            for(int i=0;i<size;i++){
                test(PlaybackRules.nextIndex(i,size,1,false,r)==(i+1)%size);
                test(PlaybackRules.nextIndex(i,size,-1,false,r)==(i+size-1)%size);
                for(int n=0;n<10;n++){
                    int next=PlaybackRules.nextIndex(i,size,1,true,r);
                    test(next>=0&&next<size&&(size==1||next!=i));
                }
            }
        }
        test(!PlaybackRules.restartPrevious(0));test(!PlaybackRules.restartPrevious(3000));test(PlaybackRules.restartPrevious(3001));
        test(MediaItem.time(0).equals("00:00"));test(MediaItem.time(65000).equals("01:05"));
        test(MediaItem.time(3601000).equals("1:00:01"));test(MediaItem.time(-1).equals("00:00"));
        MediaItem m=new MediaItem(null,"Blue Sea","Artist","Album",120000,false);
        test(m.matches("BLUE"));test(m.matches(" album "));test(m.matches(""));test(!m.matches("orange"));
        test(PlaybackRules.videoOrientation(1920,1080)==1);
        test(PlaybackRules.videoOrientation(1080,1920)==-1);
        test(PlaybackRules.videoOrientation(1440,1440)==0);
        test(PlaybackRules.videoOrientation(0,1080)==0);
        for(int rotation:new int[]{0,90,180,270,-90,360}){
            int w=PlaybackRules.displayWidth(1920,1080,rotation),h=PlaybackRules.displayHeight(1920,1080,rotation);
            test(PlaybackRules.videoOrientation(w,h)==((rotation==90||rotation==270||rotation==-90)?-1:1));
        }
        for(int vw:new int[]{720,1080,1920})for(int vh:new int[]{720,1080,1920})for(int w:new int[]{360,640,1080})for(int h:new int[]{360,640,1920}){
            float sx=PlaybackRules.fitX(w,h,vw,vh),sy=PlaybackRules.fitY(w,h,vw,vh);
            test(sx>0&&sy>0&&sx<=1&&sy<=1);
            test(Math.abs((w*sx)/(h*sy)-(float)vw/vh)<0.0001);
            test(sx==1||sy==1);
        }
        test(PlaybackRules.relativeSeek(5000,60000,-10000)==0);
        test(PlaybackRules.relativeSeek(55000,60000,10000)==60000);
        test(PlaybackRules.relativeSeek(20000,60000,10000)==30000);
        test(PlaybackRules.relativeSeek(Integer.MAX_VALUE,Integer.MAX_VALUE,10000)==Integer.MAX_VALUE);
        test(!PlaybackRules.seekImmediately(false,false));
        test(!PlaybackRules.seekImmediately(false,true));
        test(!PlaybackRules.seekImmediately(true,true));
        test(PlaybackRules.seekImmediately(true,false));
        test(PlaybackRules.libraryStatus(false,false,1,"","bad").startsWith("Grant"));
        test(PlaybackRules.libraryStatus(true,true,0,"","old error").startsWith("SCANNING"));
        test(PlaybackRules.libraryStatus(true,false,0,"","").startsWith("No indexed"));
        test(PlaybackRules.libraryStatus(true,false,0,"  ","").startsWith("No indexed"));
        test(PlaybackRules.libraryStatus(true,false,0,"search","").equals("No matching files."));
        test(PlaybackRules.libraryStatus(true,false,1,"search","").startsWith("OFFLINE"));
        test(PlaybackRules.libraryStatus(true,false,1,"search","Scan error").equals("Scan error"));
        System.out.println("Passed "+total+" playback navigation, search, time, orientation, aspect-ratio and seek checks.");
    }
}
