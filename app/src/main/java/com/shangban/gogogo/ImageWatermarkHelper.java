package com.shangban.gogogo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Typeface;
import android.os.Build;

import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 图片水印工具
 * 在照片上添加时间、地址、姓名、图标等水印
 */
public class ImageWatermarkHelper {

    private static final int LINE_COLOR = 0xFFFFFFFF;
    private static final float WATERMARK_TARGET_WIDTH = 3072f;
    private static final float WATERMARK_TARGET_HEIGHT = 4096f;
    private static final float WATERMARK_ICON_SCALE = 0.8f;
    private static final float DINGDING_ICON_SCALE = 0.3f;
    private static final String WATERMARK_NAME = "陈万林";
    private final Context context;

    public ImageWatermarkHelper(Context context) {
        this.context = context;
    }

    public Bitmap addCustomWatermark(String imagePath, String dynamicAddress) throws IOException {
        Bitmap originalBitmap = BitmapFactory.decodeFile(imagePath);
        if (originalBitmap == null) {
            throw new IOException("无法解码图片文件");
        }
        return drawWatermark(originalBitmap, dynamicAddress);
    }

    /**
     * 从输入流解码并添加水印（避免依赖 DATA 列查询真实路径）
     */
    public Bitmap addCustomWatermark(InputStream in, String dynamicAddress) throws IOException {
        Bitmap originalBitmap = BitmapFactory.decodeStream(in);
        if (originalBitmap == null) {
            throw new IOException("无法解码图片流");
        }
        return drawWatermark(originalBitmap, dynamicAddress);
    }

    /** 在已解码的位图上绘制水印（公共逻辑） */
    private Bitmap drawWatermark(Bitmap originalBitmap, String dynamicAddress) {
        Bitmap mutableBitmap = originalBitmap.copy(Bitmap.Config.ARGB_8888, true);
        originalBitmap.recycle();
        Canvas canvas = new Canvas(mutableBitmap);

        final float targetWidth = WATERMARK_TARGET_WIDTH;
        final float targetHeight = WATERMARK_TARGET_HEIGHT;
        float scaleX = mutableBitmap.getWidth() / targetWidth;
        float scaleY = mutableBitmap.getHeight() / targetHeight;
        float scale = Math.min(scaleX, scaleY);

        drawVerticalLine(canvas, mutableBitmap, scale);
        drawDate(canvas, mutableBitmap, scale);
        drawTime(canvas, mutableBitmap, scale);
        drawAddressWithIcon(canvas, mutableBitmap, dynamicAddress, scale);
        drawDingdingIcon(canvas, scale);
        return mutableBitmap;
    }

    // ==================== 适配方法 ====================
    private float calculateScaledValue(float originalValue, float scale) {
        return originalValue * scale;
    }

    // ==================== 左上角时间水印 ====================
    private void drawVerticalLine(Canvas canvas, Bitmap mutableBitmap, float scale) {
        Paint linePaint = new Paint();
        linePaint.setColor(LINE_COLOR);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(calculateScaledValue(30f, scale));
        linePaint.setAntiAlias(true);
        linePaint.setMaskFilter(new BlurMaskFilter(1f, BlurMaskFilter.Blur.NORMAL));

        float startX = calculateScaledValue(177f, scale);
        float startY = calculateScaledValue(80f, scale);
        float endX = startX;
        float endY = calculateScaledValue(540f, scale);
        canvas.drawLine(startX, startY, endX, endY, linePaint);
    }

    private Paint createBasePaint(float scale) {
        Paint paint = new Paint();
        applyTextPaintSettings(paint, scale);
        return paint;
    }

    private void applyTextPaintSettings(Paint paint, float scale) {
        paint.setColor(LINE_COLOR);
        paint.setAntiAlias(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            paint.setSubpixelText(true);
        }
        paint.setMaskFilter(new BlurMaskFilter(1f, BlurMaskFilter.Blur.NORMAL));
        paint.setTextSize(calculateScaledValue(paint.getTextSize(), scale));
    }

    private void drawDate(Canvas canvas, Bitmap mutableBitmap, float scale) {
        Paint datePaint = createBasePaint(scale);
        datePaint.setTypeface(Typeface.SANS_SERIF);
        datePaint.setTextSize(calculateScaledValue(95f, scale));
        datePaint.setTextScaleX(1.24f);
        datePaint.setTextAlign(Paint.Align.LEFT);

        String currentDate = new SimpleDateFormat("yyyy.MM.dd EEEE", Locale.getDefault()).format(new Date());
        float startX = calculateScaledValue(280f, scale);
        float topY = calculateScaledValue(400f, scale);
        canvas.drawText(currentDate, startX, topY, datePaint);
    }

    private void drawTime(Canvas canvas, Bitmap mutableBitmap, float scale) {
        Paint timePaint = createBasePaint(scale);
        timePaint.setTypeface(Typeface.SANS_SERIF);
        timePaint.setTextSize(calculateScaledValue(215f, scale));
        timePaint.setTextAlign(Paint.Align.LEFT);
        timePaint.setTextScaleX(1.10f);

        String currentTime = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        float startX = calculateScaledValue(285f, scale);
        float topY = calculateScaledValue(255f, scale);
        canvas.drawText(currentTime, startX, topY, timePaint);
    }

    // ==================== 右下角地址和姓名水印 ====================
    private void drawAddressWithIcon(Canvas canvas, Bitmap mutableBitmap, String dynamicAddress, float scale) {
        Paint addressPaint = createBasePaint(scale);
        addressPaint.setTextSize(calculateScaledValue(100f, scale));
        addressPaint.setTextAlign(Paint.Align.RIGHT);

        Bitmap dili = scaleWatermark(R.drawable.dili, WATERMARK_ICON_SCALE * scale);
        float textWidth = addressPaint.measureText(dynamicAddress);
        float textHeight = -addressPaint.ascent() + addressPaint.descent();

        final float paddingRight = calculateScaledValue(162f, scale);
        final float paddingBottom = calculateScaledValue(40f, scale);
        final float iconTextSpacing = calculateScaledValue(10f, scale);
        final float verticalSpacing = calculateScaledValue(15f, scale);

        float textX = mutableBitmap.getWidth() - paddingRight;
        float textY = mutableBitmap.getHeight() - paddingBottom - textHeight/2;

        canvas.drawText(dynamicAddress, textX, textY, addressPaint);
        float iconX = textX - textWidth - iconTextSpacing - dili.getWidth();
        float iconY = textY + (textHeight - dili.getHeight())/2 - calculateScaledValue(100f, scale);
        canvas.drawBitmap(dili, iconX, iconY, new Paint());

        Paint namePaint = createBasePaint(scale);
        namePaint.setTextSize(calculateScaledValue(100f, scale));
        namePaint.setTextAlign(Paint.Align.RIGHT);

        String name = WATERMARK_NAME;
        float nameWidth = namePaint.measureText(name);
        float nameHeight = -namePaint.ascent() + namePaint.descent();

        float nameX = textX;
        float nameY = textY - textHeight - verticalSpacing;

        Bitmap touxiang = scaleWatermark(R.drawable.touxiang, WATERMARK_ICON_SCALE * scale);
        float avatarX = nameX - nameWidth - iconTextSpacing - touxiang.getWidth() - calculateScaledValue(20f, scale);
        float avatarY = nameY - calculateScaledValue(120f, scale);

        canvas.drawText(name, nameX, nameY-20, namePaint);
        canvas.drawBitmap(touxiang, avatarX, avatarY, new Paint());
    }

    // ==================== 装饰性水印钉钉 ====================
    private void drawDingdingIcon(Canvas canvas, float scale) {
        Paint paint = new Paint();
        paint.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix()));
        paint.setAlpha(128);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_OVER));

        Bitmap dingding = scaleWatermark(R.drawable.dingding, DINGDING_ICON_SCALE * scale);
        canvas.drawBitmap(dingding, calculateScaledValue(335f, scale), calculateScaledValue(425f, scale), paint);
    }

    private Bitmap scaleWatermark(int resId, float scaleFactor) {
        Bitmap original = BitmapFactory.decodeResource(context.getResources(), resId);
        Bitmap scaled = Bitmap.createScaledBitmap(original,
                (int)(original.getWidth() * scaleFactor),
                (int)(original.getHeight() * scaleFactor), true);
        original.recycle();
        return scaled;
    }
}
