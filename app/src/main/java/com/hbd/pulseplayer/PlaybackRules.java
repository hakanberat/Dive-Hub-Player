package com.hbd.pulseplayer;
import java.util.Random;
final class PlaybackRules {
    static boolean restartPrevious(int position){return position>3000;}
    static int nextIndex(int current,int size,int direction,boolean shuffle,Random random){
        if(size<=0)return -1;
        if(shuffle&&direction>0&&size>1){
            int n=random.nextInt(size-1);
            return n>=current?n+1:n;
        }
        return Math.floorMod(current+direction,size);
    }
    static boolean rotated(int degrees){int n=Math.floorMod(degrees,360);return n==90||n==270;}
    static int displayWidth(int width,int height,int rotation){return rotated(rotation)?height:width;}
    static int displayHeight(int width,int height,int rotation){return rotated(rotation)?width:height;}
    // 1 landscape, -1 portrait, 0 unknown or square (keep current orientation).
    static int videoOrientation(int w,int h){return w<=0||h<=0?0:Integer.compare(w,h);}
    static float fitX(float w,float h,int vw,int vh){return w<=0||h<=0||vw<=0||vh<=0?1:Math.min(1f,(float)vw/vh/(w/h));}
    static float fitY(float w,float h,int vw,int vh){return w<=0||h<=0||vw<=0||vh<=0?1:Math.min(1f,(w/h)/((float)vw/vh));}
    static int relativeSeek(int position,int duration,int delta){return (int)Math.max(0,Math.min((long)Math.max(0,duration),(long)position+delta));}
}
