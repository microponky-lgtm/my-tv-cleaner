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
 * Procedural scenic wallpaper renderer for FireGlass Home v0.9.0.
 *
 * Renders ONCE into a single cached 960x540 ARGB_8888 Bitmap (~2.07 MB RAM),
 * hardware-scaled to the TV screen by ImageView for 0 ms per D-pad press and
 * buttery 60fps performance on 1 GB Mali-450 Fire OS 5 devices.
 *
 * Themes:
 *   - "twilight_lake" (default): Deep indigo dusk sky, warm sunset horizon glow,
 *     distant twilight ridges, layered dark pine silhouettes, starry/bokeh firefly
 *     sparks on the right, and calm lake reflection.
 *   - "aurora_night": Arctic midnight sky with sweeping emerald-cyan-violet aurora
 *     ribbons, mountain pines, and calm water reflection.
 *   - "obsidian": Minimalist ultra-dark obsidian glass gradient with subtle sapphire
 *     horizon glow and faint starfield.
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

        if (PrefsStore.THEME_AURORA_NIGHT.equals(theme)) {
            drawAuroraNight(canvas);
        } else if (PrefsStore.THEME_OBSIDIAN.equals(theme)) {
            drawObsidian(canvas);
        } else {
            drawTwilightLake(canvas);
        }

        sCachedTheme = theme;
        sCachedBitmap = bmp;
        return bmp;
    }

    /**
     * Twilight Lake & Pine Forest (Gathin-inspired scenic dusk).
     */
    private static void drawTwilightLake(Canvas canvas) {
        final float w = WIDTH;
        final float h = HEIGHT;
        final float horizonY = h * 0.56f;

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

        // 1. Deep indigo dusk sky transitioning to warm rose-peach sunset horizon
        LinearGradient skyGrad = new LinearGradient(
                0f, 0f, 0f, horizonY,
                new int[] {
                        0xFF0A102E,
                        0xFF142252,
                        0xFF2B3E72,
                        0xFF6B5C8A,
                        0xFFD8978E,
                        0xFFF5C9A8
                },
                new float[] {0.0f, 0.24f, 0.50f, 0.72f, 0.89f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(skyGrad);
        canvas.drawRect(0f, 0f, w, horizonY + 2f, paint);

        // 2. Warm radial sunset glow resting on the horizon
        RadialGradient sunGlow = new RadialGradient(
                w * 0.42f, horizonY,
                w * 0.48f,
                new int[] {0x70FFE1B8, 0x30F0A48C, 0x00F0A48C},
                new float[] {0.0f, 0.45f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(sunGlow);
        canvas.drawRect(0f, horizonY - h * 0.35f, w, horizonY + 2f, paint);
        paint.setShader(null);

        // 3. Crisp twilight stars in the upper dusk sky
        drawStars(canvas, new Random(7012L), 95, 0f, horizonY * 0.62f, 0xFFE8F1FF);

        // 4. Calm lake reflection below horizon
        LinearGradient lakeGrad = new LinearGradient(
                0f, horizonY, 0f, h,
                new int[] {
                        0xFFE0B49E,
                        0xFF7B678E,
                        0xFF2A3B6A,
                        0xFF142044,
                        0xFF0A1026,
                        0xFF060916
                },
                new float[] {0.0f, 0.12f, 0.32f, 0.58f, 0.82f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(lakeGrad);
        canvas.drawRect(0f, horizonY, w, h, paint);
        paint.setShader(null);

        // 5. Subtle horizontal water shimmer ripples across the lake
        drawLakeRipples(canvas, new Random(9182L), horizonY, h * 0.86f, 0x26FFE6C8, 0x1A8AB4F8);

        // 6. Distant misty twilight mountain ridges along the horizon
        drawMountainRidge(canvas, new float[] {
                0f, 0.56f, 0.08f, 0.48f, 0.18f, 0.51f, 0.29f, 0.45f,
                0.41f, 0.50f, 0.54f, 0.47f, 0.67f, 0.52f, 0.79f, 0.46f,
                0.91f, 0.50f, 1.0f, 0.47f
        }, horizonY + 2f, 0xCC24325B);

        drawMountainRidge(canvas, new float[] {
                0f, 0.56f, 0.12f, 0.51f, 0.24f, 0.54f, 0.37f, 0.50f,
                0.52f, 0.54f, 0.68f, 0.50f, 0.83f, 0.53f, 1.0f, 0.50f
        }, horizonY + 4f, 0xE6162142);

        // 7. Layered dark pine forest silhouettes across shoreline + taller framing banks
        drawPineTreeline(canvas, new Random(3311L), horizonY + 4f, 0xFF0E1733, 28, 18f, 44f, 0f, w);
        drawPineTreeline(canvas, new Random(4422L), horizonY + 10f, 0xFF080E22, 16, 40f, 88f, -15f, w * 0.24f);
        drawPineTreeline(canvas, new Random(5533L), horizonY + 12f, 0xFF080E22, 18, 42f, 96f, w * 0.74f, w + 20f);

        // 8. Soft pine shoreline reflection band in the lake
        LinearGradient shoreReflect = new LinearGradient(
                0f, horizonY + 4f, 0f, horizonY + 48f,
                new int[] {0x88080E22, 0x00080E22},
                null,
                Shader.TileMode.CLAMP);
        paint.setShader(shoreReflect);
        canvas.drawRect(0f, horizonY + 4f, w, horizonY + 48f, paint);
        paint.setShader(null);

        // 9. Golden/amber bokeh firefly sparks & sparkling foliage on the right (Gathin signature)
        drawRightSideBokehSparks(canvas, new Random(8801L));

        // 10. Subtle bottom dark scrim so the dock & All Apps grid pop cleanly
        LinearGradient bottomScrim = new LinearGradient(
                0f, h * 0.62f, 0f, h,
                new int[] {0x00050814, 0x66050814, 0xA8040712},
                new float[] {0.0f, 0.55f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(bottomScrim);
        canvas.drawRect(0f, h * 0.62f, w, h, paint);
    }

    /**
     * Aurora Night: Arctic indigo sky with luminous emerald/cyan/violet aurora curtains.
     */
    private static void drawAuroraNight(Canvas canvas) {
        final float w = WIDTH;
        final float h = HEIGHT;
        final float horizonY = h * 0.58f;

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

        LinearGradient skyGrad = new LinearGradient(
                0f, 0f, 0f, horizonY,
                new int[] {0xFF030714, 0xFF07142B, 0xFF0D2542, 0xFF123650},
                new float[] {0.0f, 0.35f, 0.72f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(skyGrad);
        canvas.drawRect(0f, 0f, w, horizonY + 2f, paint);
        paint.setShader(null);

        // Aurora ribbons (layered soft radial/linear glows)
        drawAuroraRibbon(canvas, w * 0.25f, h * 0.24f, w * 0.42f, 0x5534D399, 0x0034D399);
        drawAuroraRibbon(canvas, w * 0.58f, h * 0.20f, w * 0.45f, 0x5022D3EE, 0x0022D3EE);
        drawAuroraRibbon(canvas, w * 0.80f, h * 0.28f, w * 0.36f, 0x488B5CF6, 0x008B5CF6);
        drawAuroraRibbon(canvas, w * 0.42f, h * 0.34f, w * 0.38f, 0x3838BDF8, 0x0038BDF8);

        drawStars(canvas, new Random(2049L), 120, 0f, horizonY * 0.78f, 0xFFE6FAFF);

        // Calm arctic lake reflection
        LinearGradient lakeGrad = new LinearGradient(
                0f, horizonY, 0f, h,
                new int[] {0xFF11334A, 0xFF0C2038, 0xFF071124, 0xFF040814},
                new float[] {0.0f, 0.28f, 0.65f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(lakeGrad);
        canvas.drawRect(0f, horizonY, w, h, paint);
        paint.setShader(null);

        drawLakeRipples(canvas, new Random(2201L), horizonY, h * 0.88f, 0x2434D399, 0x1E38BDF8);

        drawMountainRidge(canvas, new float[] {
                0f, 0.58f, 0.14f, 0.46f, 0.28f, 0.52f, 0.45f, 0.43f,
                0.62f, 0.51f, 0.78f, 0.44f, 0.92f, 0.49f, 1.0f, 0.46f
        }, horizonY + 2f, 0xE6081224);

        drawPineTreeline(canvas, new Random(6123L), horizonY + 6f, 0xFF050B18, 30, 20f, 52f, 0f, w);

        LinearGradient bottomScrim = new LinearGradient(
                0f, h * 0.64f, 0f, h,
                new int[] {0x00040712, 0x80040712},
                null,
                Shader.TileMode.CLAMP);
        paint.setShader(bottomScrim);
        canvas.drawRect(0f, h * 0.64f, w, h, paint);
    }

    /**
     * Obsidian Glass: Clean ultra-dark sapphire obsidian with subtle top-left glow.
     */
    private static void drawObsidian(Canvas canvas) {
        final float w = WIDTH;
        final float h = HEIGHT;

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

        LinearGradient bg = new LinearGradient(
                0f, 0f, w * 0.4f, h,
                new int[] {0xFF050814, 0xFF0D1730, 0xFF091022, 0xFF040610},
                new float[] {0.0f, 0.36f, 0.72f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(bg);
        canvas.drawRect(0f, 0f, w, h, paint);

        RadialGradient glowTop = new RadialGradient(
                w * 0.28f, h * 0.12f, w * 0.52f,
                new int[] {0x4238BDF8, 0x181D4ED8, 0x00000000},
                new float[] {0.0f, 0.5f, 1.0f},
                Shader.TileMode.CLAMP);
        paint.setShader(glowTop);
        canvas.drawRect(0f, 0f, w, h, paint);

        RadialGradient glowRight = new RadialGradient(
                w * 0.85f, h * 0.32f, w * 0.36f,
                new int[] {0x266366F1, 0x00000000},
                null,
                Shader.TileMode.CLAMP);
        paint.setShader(glowRight);
        canvas.drawRect(0f, 0f, w, h, paint);
        paint.setShader(null);

        drawStars(canvas, new Random(5050L), 55, 0f, h * 0.60f, 0xB0CFE8FF);
    }

    private static void drawAuroraRibbon(Canvas canvas, float cx, float cy, float radius, int inner, int outer) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(cx, cy, radius, inner, outer, Shader.TileMode.CLAMP));
        canvas.save();
        canvas.scale(1.35f, 0.55f, cx, cy);
        canvas.drawCircle(cx, cy, radius, p);
        canvas.restore();
    }

    private static void drawStars(Canvas canvas, Random rng, int count, float minY, float maxY, int baseColor) {
        Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int r = (baseColor >> 16) & 0xFF;
        int g = (baseColor >> 8) & 0xFF;
        int b = baseColor & 0xFF;
        for (int i = 0; i < count; i++) {
            float x = rng.nextFloat() * WIDTH;
            float y = minY + rng.nextFloat() * (maxY - minY);
            float radius = 0.7f + rng.nextFloat() * 1.4f;
            int alpha = 70 + rng.nextInt(165);
            starPaint.setColor((alpha << 24) | (r << 16) | (g << 8) | b);
            canvas.drawCircle(x, y, radius, starPaint);
        }
    }

    private static void drawLakeRipples(Canvas canvas, Random rng, float startY, float endY, int warmColor, int coolColor) {
        Paint ripplePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ripplePaint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 42; i++) {
            float t = rng.nextFloat();
            float y = startY + 6f + t * (endY - startY);
            float x = rng.nextFloat() * WIDTH;
            float len = 18f + rng.nextFloat() * 72f;
            ripplePaint.setStrokeWidth(1.0f + rng.nextFloat() * 1.6f);
            ripplePaint.setColor(t < 0.45f ? warmColor : coolColor);
            canvas.drawLine(x, y, x + len, y, ripplePaint);
        }
    }

    private static void drawMountainRidge(Canvas canvas, float[] normCoords, float baseY, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        Path path = new Path();
        path.moveTo(0f, baseY);
        for (int i = 0; i < normCoords.length - 1; i += 2) {
            path.lineTo(normCoords[i] * WIDTH, normCoords[i + 1] * HEIGHT);
        }
        path.lineTo(WIDTH, baseY);
        path.close();
        canvas.drawPath(path, p);
    }

    private static void drawPineTreeline(
            Canvas canvas,
            Random rng,
            float baseY,
            int color,
            int count,
            float minHeight,
            float maxHeight,
            float startX,
            float endX) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);

        // Solid dark bank base
        canvas.drawRect(startX, baseY - 6f, endX, baseY + 6f, p);

        float span = endX - startX;
        for (int i = 0; i < count; i++) {
            float cx = startX + (span * i / (float) Math.max(1, count - 1)) + (rng.nextFloat() - 0.5f) * 18f;
            float treeH = minHeight + rng.nextFloat() * (maxHeight - minHeight);
            float halfW = treeH * (0.20f + rng.nextFloat() * 0.10f);
            drawSinglePine(canvas, p, cx, baseY, treeH, halfW);
        }
    }

    private static void drawSinglePine(Canvas canvas, Paint paint, float cx, float baseY, float height, float halfW) {
        Path path = new Path();
        float topY = baseY - height;
        // 3-tier conifer silhouette
        path.moveTo(cx, topY);
        path.lineTo(cx + halfW * 0.45f, topY + height * 0.34f);
        path.lineTo(cx + halfW * 0.24f, topY + height * 0.32f);
        path.lineTo(cx + halfW * 0.74f, topY + height * 0.66f);
        path.lineTo(cx + halfW * 0.46f, topY + height * 0.64f);
        path.lineTo(cx + halfW, baseY);
        path.lineTo(cx - halfW, baseY);
        path.lineTo(cx - halfW * 0.46f, topY + height * 0.64f);
        path.lineTo(cx - halfW * 0.74f, topY + height * 0.66f);
        path.lineTo(cx - halfW * 0.24f, topY + height * 0.32f);
        path.lineTo(cx - halfW * 0.45f, topY + height * 0.34f);
        path.close();
        canvas.drawPath(path, paint);
    }

    private static void drawRightSideBokehSparks(Canvas canvas, Random rng) {
        // Warm golden-amber bokeh halo + crisp firefly sparks on right third
        Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        RadialGradient clusterGlow = new RadialGradient(
                WIDTH * 0.84f, HEIGHT * 0.46f, WIDTH * 0.22f,
                new int[] {0x44FFD37A, 0x1CF59E0B, 0x00F59E0B},
                new float[] {0.0f, 0.48f, 1.0f},
                Shader.TileMode.CLAMP);
        glowPaint.setShader(clusterGlow);
        canvas.drawCircle(WIDTH * 0.84f, HEIGHT * 0.46f, WIDTH * 0.22f, glowPaint);

        // Delicate silhouette stems rising on right
        Paint stemPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        stemPaint.setColor(0x88141E36);
        stemPaint.setStrokeWidth(1.6f);
        for (int i = 0; i < 9; i++) {
            float bx = WIDTH * (0.70f + i * 0.032f) + rng.nextFloat() * 10f;
            float by = HEIGHT * 0.62f;
            float ty = HEIGHT * (0.24f + rng.nextFloat() * 0.24f);
            float tx = bx + (rng.nextFloat() - 0.5f) * 38f;
            canvas.drawLine(bx, by, tx, ty, stemPaint);
        }

        // Glowing golden & soft white bokeh firefly sparks
        Paint sparkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 85; i++) {
            float x = WIDTH * (0.64f + rng.nextFloat() * 0.35f);
            float y = HEIGHT * (0.20f + rng.nextFloat() * 0.44f);
            float r = 1.0f + rng.nextFloat() * 3.0f;

            // Soft outer halo
            int haloAlpha = 35 + rng.nextInt(55);
            sparkPaint.setColor((haloAlpha << 24) | 0xFFD470);
            canvas.drawCircle(x, y, r * 2.5f, sparkPaint);

            // Bright crisp spark core
            int coreColor = (i % 3 == 0) ? 0xFFFFF8DC : 0xFFFFD166;
            int coreAlpha = 150 + rng.nextInt(105);
            sparkPaint.setColor((coreAlpha << 24) | (coreColor & 0x00FFFFFF));
            canvas.drawCircle(x, y, r, sparkPaint);
        }
    }
}
