/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.content.Context;
import android.graphics.*;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/** A single layout for the interactive preview and the exported PNG. All positions are in output pixels. */
final class QuoteBoard extends View {
    private static final int[] COLORS={0xff20314a,0xff2072b8,0xff592457,0xff234e48,0xffa94739,0xffe6f4ff};
    static final int TRANSPARENT=6, CUSTOM=7;
    static final class Layer {
        final String text, alias, name, time;
        final boolean outgoing;
        final Bitmap media, avatar;
        private final TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private StaticLayout layout;
        private float width,height,mediaHeight,x,y,initialX,initialY,degrees;
        Layer(String text,String alias,String name,String time,boolean outgoing,Bitmap media,Bitmap avatar){
            this.text=text; this.alias=alias; this.name=name; this.time=time;
            this.outgoing=outgoing; this.media=media; this.avatar=avatar;
        }

        @SuppressWarnings("deprecation")
        private void measure(int size) {
            paint.setTextSize(size);
            int wrap=media==null?Math.min(800,Math.max(312,(int)Math.ceil(Layout.getDesiredWidth(text,paint))+2)):600;
            layout=text.isEmpty()?null:new StaticLayout(text,paint,wrap,Layout.Alignment.ALIGN_NORMAL,1.04f,0,false);
            mediaHeight=media==null?0:Math.min(size*8f,wrap*media.getHeight()/(float)media.getWidth())+8;
            width=wrap+48;
            height=(layout==null?0:layout.getHeight())+mediaHeight+62;
        }

        private boolean hit(float px,float py) {
            double theta=Math.toRadians(degrees);
            float dx=px-x,dy=py-y;
            return Math.abs(dx*Math.cos(theta)+dy*Math.sin(theta))<=width/2
                && Math.abs(dy*Math.cos(theta)-dx*Math.sin(theta))<=height/2;
        }

        private void draw(Canvas c,boolean light,boolean names,boolean focus) {
            c.save();
            c.translate(x,y);
            c.rotate(degrees);
            c.translate(-width/2,-height/2);
            Paint b=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
            b.setColor(light?(outgoing?0xffd0fad7:Color.WHITE):(outgoing?0xff265a83:0xff202f40));
            c.drawRoundRect(0,0,width,height,26,26,b);
            if(focus){
                b.setStyle(Paint.Style.STROKE); b.setStrokeWidth(5); b.setColor(0xff47bdff);
                c.drawRoundRect(0,0,width,height,26,26,b); b.setStyle(Paint.Style.FILL);
            }
            TextPaint who=new TextPaint(Paint.ANTI_ALIAS_FLAG);
            who.setTextSize(25); who.setTypeface(Typeface.DEFAULT_BOLD);
            who.setColor(light?0xff145178:0xffb6e4ff);
            float left=24;
            if(names && avatar!=null) {
                c.save();
                Path circle=new Path();
                circle.addCircle(38,23,17,Path.Direction.CW);
                c.clipPath(circle);
                c.drawBitmap(avatar,null,new RectF(21,6,55,40),b);
                c.restore();
                left=66;
            }
            c.drawText(TextUtils.ellipsize(names?name:alias,who,width-left-108,TextUtils.TruncateAt.END).toString(),left,32,who);
            who.setTextSize(21); who.setTypeface(Typeface.DEFAULT);
            c.drawText(time,width-24-who.measureText(time),32,who);
            if(media!=null){
                float scale=Math.min((width-48)/media.getWidth(),(mediaHeight-8)/media.getHeight());
                float w=scale*media.getWidth(),h=scale*media.getHeight();
                c.drawBitmap(media,null,new RectF((width-w)/2,42,(width+w)/2,42+h),b);
            }
            if(layout!=null){
                c.translate(24,42+mediaHeight);
                paint.setColor(light?0xff0f202c:Color.WHITE);
                layout.draw(c);
            }
            c.restore();
        }
    }

    static final class Scene {
        final ArrayList<Layer> layers;
        final ArrayList<Layer> original;
        Layer selected;
        int color;
        Bitmap photo;
        boolean names;

        Scene(List<Layer> items) {
            if(items.isEmpty()||items.size()>10)throw new IllegalArgumentException();
            layers=new ArrayList<>(items);
            original=new ArrayList<>(items);
            float sum=0;
            for(int font=48;font>=20;font-=2) {
                sum=0;
                for(Layer l:layers){
                    l.measure(font);
                    sum+=l.height+10;
                }
                if(sum<=1040)break;
            }
            // Scale the complete conversation when pictures or long messages require it.
            if(sum>2080)throw new IllegalArgumentException();
            scale=Math.min(1,1040/sum);
            float y=(1080/scale-sum)/2;
            for(Layer l:layers) {
                l.initialX=(l.outgoing?1080/scale-60-l.width/2:60+l.width/2);
                l.initialY=y+l.height/2;
                y+=l.height+10;
            }
            reset();
        }
        final float scale;
        void reset(){
            layers.clear(); layers.addAll(original);
            for(Layer l:layers){l.x=l.initialX;l.y=l.initialY;l.degrees=0;}
            selected=layers.get(layers.size()-1);
        }
        boolean select(float x,float y) {
            for(int i=layers.size()-1;i>=0;i--){
                Layer layer=layers.get(i);
                if(layer.hit(x/scale,y/scale)){
                    selected=layers.remove(i);
                    layers.add(selected);
                    return true;
                }
            }
            return false;
        }
        void rotate(int delta){selected.degrees=(selected.degrees+delta)%360;}
        void move(float dx,float dy){
            selected.x=Math.max(0,Math.min(1080/scale,selected.x+dx/scale));
            selected.y=Math.max(0,Math.min(1080/scale,selected.y+dy/scale));
        }
        void render(Canvas c,boolean editing) {
            c.save();
            c.clipRect(0,0,1080,1080);
            Paint bg=new Paint(Paint.FILTER_BITMAP_FLAG);
            if(color==CUSTOM && photo!=null){
                int w=photo.getWidth(),h=photo.getHeight(),s=Math.min(w,h);
                c.drawBitmap(photo,new Rect((w-s)/2,(h-s)/2,(w-s)/2+s,(h-s)/2+s),new Rect(0,0,1080,1080),bg);
            } else if(color!=TRANSPARENT && color!=CUSTOM) {
                bg.setShader(new LinearGradient(0,0,1080,1080,COLORS[color],color==5?0xffb7d2ca:0xff080c16,Shader.TileMode.CLAMP));
                c.drawRect(0,0,1080,1080,bg);
            }
            c.scale(scale,scale);
            for(Layer l:layers)l.draw(c,color==5,names,editing && l==selected);
            c.restore();
        }
        Bitmap png() {
            Bitmap image=Bitmap.createBitmap(1080,1080,Bitmap.Config.ARGB_8888);
            render(new Canvas(image),false);
            return image;
        }
    }

    private float prevX,prevY;
    private final Scene scene;
    QuoteBoard(Context c,Scene editor) {super(c);scene=editor;setClickable(true);}
    @Override protected void onMeasure(int w,int h){
        int size=Math.min(MeasureSpec.getSize(w),MeasureSpec.getSize(h));
        setMeasuredDimension(size,size);
    }
    @Override protected void onDraw(Canvas c){
        c.save();c.scale(getWidth()/1080f,getHeight()/1080f);
        scene.render(c,true);c.restore();
    }
    @Override public boolean onTouchEvent(MotionEvent event) {
        if(getWidth()<=0)return false;
        float x=1080*event.getX()/getWidth(),y=1080*event.getY()/getHeight();
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                if(!scene.select(x,y))return false;
                getParent().requestDisallowInterceptTouchEvent(true);
                break;
            case MotionEvent.ACTION_MOVE: scene.move(x-prevX,y-prevY);break;
            case MotionEvent.ACTION_UP: performClick();break;
            case MotionEvent.ACTION_CANCEL: break;
            default:return true;
        }
        prevX=x;prevY=y;invalidate();
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
