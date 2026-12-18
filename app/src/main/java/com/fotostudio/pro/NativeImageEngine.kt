package com.fotostudio.pro
import android.graphics.Bitmap
import org.json.JSONObject
import kotlin.math.*

/** Native CPU image processor. Slider values follow FotoStudio's editor ranges. */
object NativeImageEngine {
    fun process(input: Bitmap, p: JSONObject): Bitmap {
        val out=input.copy(Bitmap.Config.ARGB_8888,true)
        val w=out.width; val h=out.height
        if(w<1||h<1)return out
        val px=IntArray(w*h); out.getPixels(px,0,w,0,0,w,h)
        val exposure=p.optDouble("exposure",0.0).coerceIn(-100.0,100.0)
        val brightness=p.optDouble("brightness",0.0).coerceIn(-100.0,100.0)
        val contrast=(1.0+p.optDouble("contrast",0.0).coerceIn(-100.0,150.0)/100.0).coerceIn(0.0,2.5)
        val saturation=(1.0+p.optDouble("saturation",0.0).coerceIn(-100.0,150.0)/100.0).coerceIn(0.0,2.5)
        val temperature=p.optDouble("temperature",0.0).coerceIn(-100.0,100.0)*0.42
        val tint=p.optDouble("tint",0.0).coerceIn(-100.0,100.0)*0.28
        val highlights=p.optDouble("highlights",0.0).coerceIn(-100.0,100.0)
        val shadows=p.optDouble("shadows",0.0).coerceIn(-100.0,100.0)
        val vignette=p.optDouble("vignette",0.0).coerceIn(0.0,100.0)/100.0
        val grain=p.optDouble("grain",0.0).coerceIn(0.0,50.0)
        val sharp=p.optDouble("sharpness",0.0).coerceIn(0.0,100.0)/100.0
        val gain=2.0.pow(exposure/100.0); val cx=(w-1)/2.0; val cy=(h-1)/2.0
        val maxD=hypot(cx,cy).coerceAtLeast(1.0); val rng=java.util.Random(0x46535455L)
        for(y in 0 until h) for(x in 0 until w) {
            val i=y*w+x; val c=px[i]; val a=c ushr 24
            var r=(c shr 16 and 255).toDouble(); var g=(c shr 8 and 255).toDouble(); var b=(c and 255).toDouble()
            val lum=(0.2126*r+0.7152*g+0.0722*b)/255.0
            val tone=shadows*(1.0-lum*2.0).coerceIn(0.0,1.0)*0.55+highlights*((lum-0.5)*2.0).coerceIn(0.0,1.0)*0.55
            r=((r*gain+brightness*1.25+tone-128.0)*contrast+128.0)
            g=((g*gain+brightness*1.25+tone-128.0)*contrast+128.0)
            b=((b*gain+brightness*1.25+tone-128.0)*contrast+128.0)
            val gray=0.2126*r+0.7152*g+0.0722*b
            r=gray+(r-gray)*saturation+temperature+tint
            g=gray+(g-gray)*saturation-tint*0.45
            b=gray+(b-gray)*saturation-temperature
            if(vignette>0){val d=hypot(x-cx,y-cy)/maxD;val f=(1.0-vignette*d.pow(1.7)*0.82).coerceAtLeast(0.0);r*=f;g*=f;b*=f}
            if(grain>0){val n=(rng.nextDouble()-0.5)*grain*1.25;r+=n;g+=n;b+=n}
            px[i]=(a shl 24) or (r.roundToInt().coerceIn(0,255) shl 16) or (g.roundToInt().coerceIn(0,255) shl 8) or b.roundToInt().coerceIn(0,255)
        }
        if(sharp>0&&w>=3&&h>=3){
            val src=px.copyOf();val amount=sharp*1.35
            for(y in 1 until h-1) for(x in 1 until w-1){
                val i=y*w+x;val c=src[i]
                fun ch(v:Int,k:Int)=when(k){0->v shr 16 and 255;1->v shr 8 and 255;else->v and 255}
                val vals=IntArray(3)
                for(k in 0..2){val center=ch(c,k);val avg=(ch(src[i-w],k)+ch(src[i+w],k)+ch(src[i-1],k)+ch(src[i+1],k))/4.0;vals[k]=(center+(center-avg)*amount).roundToInt().coerceIn(0,255)}
                px[i]=(c and -0x1000000) or (vals[0] shl 16) or (vals[1] shl 8) or vals[2]
            }
        }
        out.setPixels(px,0,w,0,0,w,h);return out
    }
}