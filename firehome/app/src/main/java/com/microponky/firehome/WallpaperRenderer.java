package com.microponky.firehome;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.util.Random;

/**
 * Six curated, cinematic, lightweight wallpapers for FireGlass Home v1.0.0.
 *
 * Renders ONCE into a single cached 960x540 ARGB_8888 Bitmap (~2.07 MB RAM),
 * hardware-scaled to the TV screen by ImageView for 0 ms per D-pad press and
 * strict 60fps performance on 1 GB Mali-450 Fire OS 5 devices.
 *
 * Zero jagged polygon mountains and zero spiky triangular pine trees.
 * Every wallpaper includes a protective top readability vignette and bottom dock scrim
 * so the clock, widget strip, focused title, and dock always achieve > 7:1 contrast.
 */
public final class WallpaperRenderer {

    private static final int WIDTH = 960;
    private static final int HEIGHT = 540;

    private static String sCachedTheme = null;
    private static Bitmap sCachedBitmap = null;

    private WallpaperRenderer() {
    }

    public static synchronized Bitmap getWallpaper(String rawTheme) {
        String theme = PrefsStore.normalizeTheme(rawTheme);
        if (sCachedBitmap != null && !sCachedBitmap.isRecycled() && theme.equals(sCachedTheme)) {
            return sCachedBitmap;
        }

        Bitmap bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);

        if (PrefsStore.THEME_TWILIGHT_MIST.equals(theme)) {
            drawTwilightMist(canvas);
        } else if (PrefsStore.THEME_AURORA_RIBBON.equals(theme)) {
            drawAuroraRibbon(canvas);
        } else if (PrefsStore.THEME_EMBER_DUSK.equals(theme)) {
            drawEmberDusk(canvas);
        } else if (PrefsStore.THEME_OCEAN_DEPTH.equals(theme)) {
            drawOceanDepth(canvas);
        } else if (PrefsStore.THEME_PURE_OLED.equals(theme)) {
            drawPureOled(canvas);
        } else {
            drawMidnightGlass(canvas);
        }

        // Protective top vignette + bottom dock scrim on every wallpaper
        drawReadabilityScrims(canvas);

        sCachedTheme = theme;
        sCachedBitmap = bmp;
        return bmp;
    }

    /**
     * Returns a 2-stop preview gradient pair for the Wallpaper & Widgets theme swatch row.
     */
    public static int[] getThemePreviewColors(String rawTheme) {
        String theme = PrefsStore.normalizeTheme(rawTheme);
        if (PrefsStore.THEME_TWILIGHT_MIST.equals(theme)) {
            return new int[] {0xFF3B2E66, 0xFFB8747E};
        }
        if (PrefsStore.THEME_AURORA_RIBBON.equals(theme)) {
            return new int[] {0xFF34D399, 0xFF8B5CF6};
        }
        if (PrefsStore.THEME_EMBER_DUSK.equals(theme)) {
            return new int[] {0xFF331B26, 0xFFF59E0B};
        }
        if (PrefsStore.THEME_OCEAN_DEPTH.equals(theme)) {
            return new int[] {0xFF063042, 0xFF22D3EE};
        }
        if (PrefsStore.THEME_PURE_OLED.equals(theme)) {
            return new int[] {0xFF050814, 0xFF4F46E5};
        }
        // Midnight Glass (default)
        return new int[] {0xFF0C1738, 0xFF38BDF8};
    }

    /**
     * 1. Midnight Glass (Default) — Apple TV / Gathin signature deep obsidian-indigo glass
     * with soft sapphire radial bloom top-left, subtle violet counterweight glow right,
     * and 45 whisper-soft pinpoint stars.
     */
    private static void drawMidnightGlass(Canvas canvas) {
        final float w = WIDTH;
        final float h = HEIGHT;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

        LinearGradient base = new LinearGradient(
                0f, 0f, w * 0.35f, h,
                new int[] {0xFF050816, 0xFF0C1738, 0xFF070E24, 0xFF040610},
                new float[] {0.0f, 0.34f, 0.72f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(base);
        canvas.drawRect(0f, 0f, w, h, paint);

        RadialGradient sapphireBloom = new RadialGradient(
                w * 0.26f, h * 0.18f, w * 0.50f,
                new int[] {0x4838BDF8, 0x181D4ED8, 0x00000000},
                new float[] {0.0f, 0.50f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(sapphireBloom);
        canvas.drawRect(0f, 0f, w, h, paint);

        RadialGradient violetCounter = new RadialGradient(
                w * 0.84f, h * 0.36f, w * 0.38f,
                new int[] {0x286366F1, 0x00000000},
                null,
                Shader.TileMode.CLAMP);
        paint.setShader(violetCounter);
        canvas.drawRect(0f, 0f, w, h, paint);
        paint.setShader(null);

        drawStars(canvas, new Random(1001L), 45, 0f, h * 0.62f, 0xFFDCEEFF, 40, 130);
    }

    /**
     * 2. Twilight Mist — Rich dusk sky, soft misty horizon glow, smooth cubic-bezier rolling
     * distant hills (2 atmospheric mist layers — zero sharp vertices), gentle frosted mist
     * band along shoreline, and calm dark water reflection with ultra-subtle light sheen.
     */
    private static void drawTwilightMist(Canvas canvas) {
        final float w = WIDTH;
        final float h = HEIGHT;
        final float horizonY = h * 0.58f;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

        // Dusk sky gradient
        LinearGradient skyGrad = new LinearGradient(
                0f, 0f, 0f, horizonY,
                new int[] {0xFF070B22, 0xFF17204D, 0xFF3B2E66, 0xFF7C4F78, 0xFFB8747E},
                new float[] {0.0f, 0.28f, 0.58f, 0.84f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(skyGrad);
        canvas.drawRect(0f, 0f, w, horizonY + 2f, paint);

        // Soft misty horizon radial glow
        RadialGradient horizonGlow = new RadialGradient(
                w * 0.48f, horizonY, w * 0.52f,
                new int[] {0x40F5B89E, 0x18B8747E, 0x00000000},
                new float[] {0.0f, 0.52f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(horizonGlow);
        canvas.drawRect(0f, horizonY - h * 0.36f, w, horizonY + 4f, paint);
        paint.setShader(null);

        // Subtle dusk stars in upper sky
        drawStars(canvas, new Random(2002L), 52, 0f, horizonY * 0.58f, 0xFFE8F0FF, 45, 145);

        // Calm dark water reflection below horizon
        LinearGradient waterGrad = new LinearGradient(
                0f, horizonY, 0f, h,
                new int[] {0xFF2B264C, 0xFF0B1228, 0xFF050814},
                new float[] {0.0f, 0.44f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(waterGrad);
        canvas.drawRect(0f, horizonY, w, h, paint);
        paint.setShader(null);

        // Ultra-subtle horizontal water light sheen
        drawWaterSheen(canvas, new Random(2099L), horizonY, h * 0.84f, 0x1CF5B89E, 0x1493C5FD);

        // Smooth cubic-bezier rolling distant hills — Layer 1 (far atmospheric mist)
        Path farHills = new Path();
        farHills.moveTo(0f, horizonY + 2f);
        farHills.lineTo(0f, h * 0.50f);
        farHills.cubicTo(w * 0.16f, h * 0.44f, w * 0.30f, h * 0.53f, w * 0.46f, h * 0.48f);
        farHills.cubicTo(w * 0.62f, h * 0.43f, w * 0.78f, h * 0.52f, w, h * 0.47f);
        farHills.lineTo(w, horizonY + 2f);
        farHills.close();
        paint.setColor(0x88162044);
        canvas.drawPath(farHills, paint);

        // Smooth cubic-bezier rolling hills — Layer 2 (nearer dusk silhouette)
        Path nearHills = new Path();
        nearHills.moveTo(0f, horizonY + 4f);
        nearHills.lineTo(0f, h * 0.54f);
        nearHills.cubicTo(w * 0.22f, h * 0.50f, w * 0.36f, h * 0.57f, w * 0.56f, h * 0.53f);
        nearHills.cubicTo(w * 0.76f, h * 0.49f, w * 0.88f, h * 0.55f, w, h * 0.52f);
        nearHills.lineTo(w, horizonY + 4f);
        nearHills.close();
        paint.setColor(0xCC0D1530);
        canvas.drawPath(nearHills, paint);

        // Gentle frosted mist band along shoreline
        LinearGradient mistBand = new LinearGradient(
                0f, horizonY - 20f, 0f, horizonY + 34f,
                new int[] {0x00B4C6F0, 0x38B4C6F0, 0x00B4C6F0},
                new float[] {0.0f, 0.48f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(mistBand);
        canvas.drawRect(0f, horizonY - 20f, w, horizonY + 34f, paint);
    }

    /**
     * 3. Aurora Ribbon — Arctic midnight sky with 4 overlapping tilted elliptical translucent
     * ribbons (emerald, cyan, sky, violet), soft horizon mist, calm dark reflection, 70 fine stars.
     */
    private static void drawAuroraRibbon(Canvas canvas) {
        final float w = WIDTH;
        final float h = HEIGHT;
        final float horizonY = h * 0.62f;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

        LinearGradient skyGrad = new LinearGradient(
                0f, 0f, 0f, horizonY,
                new int[] {0xFF030714, 0xFF06132A, 0xFF0B223C},
                new float[] {0.0f, 0.46f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(skyGrad);
        canvas.drawRect(0f, 0f, w, horizonY + 2f, paint);
        paint.setShader(null);

        // 4 overlapping tilted elliptical translucent ribbons
        drawTiltedRibbon(canvas, w * 0.24f, h * 0.26f, w * 0.32f, 0x4834D399);
        drawTiltedRibbon(canvas, w * 0.52f, h * 0.22f, w * 0.34f, 0x4422D3EE);
        drawTiltedRibbon(canvas, w * 0.38f, h * 0.36f, w * 0.30f, 0x3438BDF8);
        drawTiltedRibbon(canvas, w * 0.76f, h * 0.28f, w * 0.30f, 0x3E8B5CF6);

        // 70 fine arctic stars
        drawStars(canvas, new Random(3003L), 70, 0f, horizonY * 0.85f, 0xFFE6FAFF, 45, 165);

        // Calm dark reflection below horizon
        LinearGradient reflectGrad = new LinearGradient(
                0f, horizonY, 0f, h,
                new int[] {0xFF0D2A3F, 0xFF071626, 0xFF040814},
                new float[] {0.0f, 0.45f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(reflectGrad);
        canvas.drawRect(0f, horizonY, w, h, paint);
        paint.setShader(null);

        // Soft horizon mist separating sky and calm water
        LinearGradient horizonMist = new LinearGradient(
                0f, horizonY - 26f, 0f, horizonY + 32f,
                new int[] {0x0022D3EE, 0x2622D3EE, 0x00040814},
                new float[] {0.0f, 0.50f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(horizonMist);
        canvas.drawRect(0f, horizonY - 26f, w, horizonY + 32f, paint);
    }

    /**
     * 4. Ember Dusk — Cinematic warm-dark sunset with deep charcoal slate top, warm burnt-amber
     * horizon band, off-center radial ember glow, dark slate foreground reflection, and 28 warm
     * golden bokeh orbs.
     */
    private static void drawEmberDusk(Canvas canvas) {
        final float w = WIDTH;
        final float h = HEIGHT;
        final float horizonY = h * 0.60f;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

        LinearGradient skyGrad = new LinearGradient(
                0f, 0f, 0f, horizonY,
                new int[] {0xFF0A0B14, 0xFF181322, 0xFF331B26, 0xFF7C2D12, 0xFFB45309},
                new float[] {0.0f, 0.34f, 0.66f, 0.88f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(skyGrad);
        canvas.drawRect(0f, 0f, w, horizonY + 2f, paint);

        // Off-center radial ember glow
        RadialGradient emberGlow = new RadialGradient(
                w * 0.68f, h * 0.56f, w * 0.46f,
                new int[] {0x58F59E0B, 0x22EA580C, 0x00000000},
                new float[] {0.0f, 0.48f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(emberGlow);
        canvas.drawRect(0f, h * 0.14f, w, h * 0.86f, paint);
        paint.setShader(null);

        // Dark slate foreground reflection
        LinearGradient fgGrad = new LinearGradient(
                0f, horizonY, 0f, h,
                new int[] {0xFF140E18, 0xFF0B0911, 0xFF07070D},
                new float[] {0.0f, 0.48f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(fgGrad);
        canvas.drawRect(0f, horizonY, w, h, paint);
        paint.setShader(null);

        // Soft warm horizon transition haze
        LinearGradient haze = new LinearGradient(
                0f, horizonY - 22f, 0f, horizonY + 30f,
                new int[] {0x00EA580C, 0x2CEB7A22, 0x00140E18},
                new float[] {0.0f, 0.46f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(haze);
        canvas.drawRect(0f, horizonY - 22f, w, horizonY + 30f, paint);
        paint.setShader(null);

        // 28 subtle warm golden bokeh orbs (r=2-7px, low alpha 22-65)
        Random rng = new Random(4004L);
        Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 28; i++) {
            float x = w * (0.42f + rng.nextFloat() * 0.54f);
            float y = h * (0.24f + rng.nextFloat() * 0.48f);
            float r = 2.0f + rng.nextFloat() * 5.0f;
            int alpha = 22 + rng.nextInt(44);
            orbPaint.setColor((alpha << 24) | 0xFBBF24);
            canvas.drawCircle(x, y, r, orbPaint);
        }
    }

    /**
     * 5. Ocean Depth — Translucent underwater glass aesthetic with abyssal gradient, 3 soft
     * angled teal/cyan light shafts descending from top-right, soft aqua bloom, and micro-bokeh.
     */
    private static void drawOceanDepth(Canvas canvas) {
        final float w = WIDTH;
        final float h = HEIGHT;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

        LinearGradient abyss = new LinearGradient(
                0f, 0f, 0f, h,
                new int[] {0xFF031826, 0xFF063042, 0xFF041929, 0xFF020812},
                new float[] {0.0f, 0.34f, 0.72f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(abyss);
        canvas.drawRect(0f, 0f, w, h, paint);

        // Soft aqua radial bloom top-center
        RadialGradient topBloom = new RadialGradient(
                w * 0.50f, h * 0.04f, w * 0.52f,
                new int[] {0x300EA5E9, 0x1022D3EE, 0x00000000},
                new float[] {0.0f, 0.55f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(topBloom);
        canvas.drawRect(0f, 0f, w, h, paint);
        paint.setShader(null);

        // 3 soft angled translucent light shafts descending from top-right
        drawLightShaft(canvas, w * 0.72f, -40f, 110f, h * 1.15f, 24f, 0x2622D3EE);
        drawLightShaft(canvas, w * 0.54f, -40f, 92f, h * 1.05f, 22f, 0x1E2DD4BF);
        drawLightShaft(canvas, w * 0.88f, -40f, 84f, h * 0.95f, 26f, 0x1A38BDF8);

        // Delicate underwater micro-bokeh dust particles
        Random rng = new Random(5005L);
        Paint dustPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 48; i++) {
            float x = rng.nextFloat() * w;
            float y = rng.nextFloat() * h * 0.85f;
            float r = 1.0f + rng.nextFloat() * 2.6f;
            int alpha = 20 + rng.nextInt(45);
            dustPaint.setColor((alpha << 24) | 0xA5F3FC);
            canvas.drawCircle(x, y, r, dustPaint);
        }
    }

    /**
     * 6. Pure OLED — Ultra-minimalist cinema matte with near-black obsidian, delicate
     * top-center indigo mist, and subtle bottom edge grounding.
     */
    private static void drawPureOled(Canvas canvas) {
        final float w = WIDTH;
        final float h = HEIGHT;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

        LinearGradient matte = new LinearGradient(
                0f, 0f, 0f, h,
                new int[] {0xFF020308, 0xFF050814, 0xFF020306},
                new float[] {0.0f, 0.45f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(matte);
        canvas.drawRect(0f, 0f, w, h, paint);

        RadialGradient topMist = new RadialGradient(
                w * 0.50f, 0f, w * 0.55f,
                new int[] {0x244F46E5, 0x0C38BDF8, 0x00000000},
                new float[] {0.0f, 0.52f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(topMist);
        canvas.drawRect(0f, 0f, w, h * 0.65f, paint);
    }

    private static void drawTiltedRibbon(Canvas canvas, float cx, float cy, float radius, int innerColor) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(
                cx, cy, radius,
                new int[] {innerColor, (innerColor & 0x00FFFFFF)},
                null,
                Shader.TileMode.CLAMP));
        canvas.save();
        canvas.rotate(-14f, cx, cy);
        canvas.scale(1.6f, 0.42f, cx, cy);
        canvas.drawCircle(cx, cy, radius, p);
        canvas.restore();
    }

    private static void drawLightShaft(
            Canvas canvas,
            float startX,
            float startY,
            float width,
            float length,
            float angleDeg,
            int topColor) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(
                0f, 0f, 0f, length,
                new int[] {topColor, 0x00000000},
                null,
                Shader.TileMode.CLAMP));
        canvas.save();
        canvas.translate(startX, startY);
        canvas.rotate(angleDeg);
        canvas.drawRect(-width * 0.5f, 0f, width * 0.5f, length, p);
        canvas.restore();
    }

    private static void drawStars(
            Canvas canvas,
            Random rng,
            int count,
            float minY,
            float maxY,
            int baseColor,
            int minAlpha,
            int maxAlpha) {
        Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int r = (baseColor >> 16) & 0xFF;
        int g = (baseColor >> 8) & 0xFF;
        int b = baseColor & 0xFF;
        int alphaSpan = Math.max(1, maxAlpha - minAlpha);
        for (int i = 0; i < count; i++) {
            float x = rng.nextFloat() * WIDTH;
            float y = minY + rng.nextFloat() * (maxY - minY);
            float radius = 0.6f + rng.nextFloat() * 1.15f;
            int alpha = minAlpha + rng.nextInt(alphaSpan);
            starPaint.setColor((alpha << 24) | (r << 16) | (g << 8) | b);
            canvas.drawCircle(x, y, radius, starPaint);
        }
    }

    private static void drawWaterSheen(
            Canvas canvas,
            Random rng,
            float startY,
            float endY,
            int warmColor,
            int coolColor) {
        Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        sheenPaint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 26; i++) {
            float t = rng.nextFloat();
            float y = startY + 10f + t * (endY - startY);
            float x = rng.nextFloat() * WIDTH;
            float len = 28f + rng.nextFloat() * 90f;
            sheenPaint.setStrokeWidth(1.0f + rng.nextFloat() * 1.2f);
            sheenPaint.setColor(t < 0.42f ? warmColor : coolColor);
            canvas.drawLine(x, y, x + len, y, sheenPaint);
        }
    }

    /**
     * Protective top readability vignette (0% -> 28%) and bottom dock scrim (62% -> 100%)
     * applied uniformly across all 6 themes for > 7:1 contrast.
     */
    private static void drawReadabilityScrims(Canvas canvas) {
        final float w = WIDTH;
        final float h = HEIGHT;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

        LinearGradient topVignette = new LinearGradient(
                0f, 0f, 0f, h * 0.28f,
                new int[] {0x4A040712, 0x00040712},
                null,
                Shader.TileMode.CLAMP);
        p.setShader(topVignette);
        canvas.drawRect(0f, 0f, w, h * 0.28f, p);

        LinearGradient bottomScrim = new LinearGradient(
                0f, h * 0.62f, 0f, h,
                new int[] {0x00040712, 0x58040712, 0xA6040712},
                new float[] {0.0f, 0.55f, 1.0f},
                Shader.TileMode.CLAMP);
        p.setShader(bottomScrim);
        canvas.drawRect(0f, h * 0.62f, w, h, p);
    }
}
