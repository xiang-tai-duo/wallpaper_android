/*
 * ZoomableImageView.java
 *
 * Custom ImageView supporting pinch-to-zoom and double-tap gestures.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewParent;

import androidx.appcompat.widget.AppCompatImageView;

public final class ZoomableImageView extends AppCompatImageView {

    public interface OnSingleTapListener {
        void onSingleTap();
    }

    private final Matrix matrix = new Matrix();
    private final float[] values = new float[9];
    private final RectF drawableRect = new RectF();
    private ScaleGestureDetector scaleDetector;
    private GestureDetector gestureDetector;
    private boolean initialized;
    private float baseScale = 1.0f;
    private OnSingleTapListener singleTapListener;

    public ZoomableImageView(Context context) {
        super(context);
        init(context);
    }

    public ZoomableImageView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public void setOnSingleTapListener(OnSingleTapListener listener) {
        this.singleTapListener = listener;
    }

    private void init(Context context) {
        super.setScaleType(ScaleType.MATRIX);
        scaleDetector = new ScaleGestureDetector(context, new ScaleListener());
        gestureDetector = new GestureDetector(context, new GestureListener());
        setOnTouchListener((v, event) -> {
            scaleDetector.onTouchEvent(event);
            gestureDetector.onTouchEvent(event);
            updateParentIntercept(event);
            if (event.getAction() == MotionEvent.ACTION_UP) {
                applyBounds();
            }
            return true;
        });
    }

    private void updateParentIntercept(MotionEvent event) {
        ViewParent parent = getParent();
        if (parent != null) {
            boolean zoomed = isZoomed();
            boolean multiTouch = event.getPointerCount() > 1;
            parent.requestDisallowInterceptTouchEvent(zoomed || multiTouch);
        }
    }

    public boolean isZoomed() {
        boolean result = currentScale() > baseScale * Constants.ZOOM_THRESHOLD_RATIO;
        return result;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (changed) {
            initialized = false;
        }
        fitCenter();
    }

    @Override
    public void setImageDrawable(Drawable drawable) {
        super.setImageDrawable(drawable);
        initialized = false;
        fitCenter();
    }

    private void fitCenter() {
        Drawable drawable = getDrawable();
        if (drawable != null && !initialized && getWidth() > 0 && getHeight() > 0) {
            int dWidth = drawable.getIntrinsicWidth();
            int dHeight = drawable.getIntrinsicHeight();
            if (dWidth > 0 && dHeight > 0) {
                float viewWidth = getWidth();
                float viewHeight = getHeight();
                float scale = Math.min(viewWidth / dWidth, viewHeight / dHeight);
                float dx = (viewWidth - dWidth * scale) / 2f;
                float dy = (viewHeight - dHeight * scale) / 2f;
                matrix.reset();
                matrix.postScale(scale, scale);
                matrix.postTranslate(dx, dy);
                setImageMatrix(matrix);
                baseScale = scale;
                initialized = true;
            }
        }
    }

    private float currentScale() {
        matrix.getValues(values);
        float value = values[Matrix.MSCALE_X];
        return value;
    }

    private void applyBounds() {
        Drawable drawable = getDrawable();
        if (drawable != null) {
            drawableRect.set(0, 0, drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight());
            matrix.mapRect(drawableRect);
            float dx = 0f;
            float dy = 0f;
            float viewWidth = getWidth();
            float viewHeight = getHeight();
            if (drawableRect.width() <= viewWidth) {
                dx = (viewWidth - drawableRect.width()) / 2f - drawableRect.left;
            } else if (drawableRect.left > 0) {
                dx = -drawableRect.left;
            } else if (drawableRect.right < viewWidth) {
                dx = viewWidth - drawableRect.right;
            }
            if (drawableRect.height() <= viewHeight) {
                dy = (viewHeight - drawableRect.height()) / 2f - drawableRect.top;
            } else if (drawableRect.top > 0) {
                dy = -drawableRect.top;
            } else if (drawableRect.bottom < viewHeight) {
                dy = viewHeight - drawableRect.bottom;
            }
            matrix.postTranslate(dx, dy);
            setImageMatrix(matrix);
        }
    }

    private final class ScaleListener extends ScaleGestureDetector.SimpleOnScaleGestureListener {
        @Override
        public boolean onScale(ScaleGestureDetector detector) {
            float scaleFactor = detector.getScaleFactor();
            float current = currentScale();
            float target = current * scaleFactor;
            float min = baseScale;
            float max = baseScale * Constants.ZOOM_MAX_SCALE;
            if (target < min) {
                scaleFactor = min / current;
            } else if (target > max) {
                scaleFactor = max / current;
            }
            matrix.postScale(scaleFactor, scaleFactor, detector.getFocusX(), detector.getFocusY());
            setImageMatrix(matrix);
            return true;
        }
    }

    private final class GestureListener extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
            if (isZoomed()) {
                matrix.postTranslate(-distanceX, -distanceY);
                setImageMatrix(matrix);
            }
            return true;
        }

        @Override
        public boolean onSingleTapConfirmed(MotionEvent e) {
            if (singleTapListener != null) {
                singleTapListener.onSingleTap();
            }
            return true;
        }

        @Override
        public boolean onDoubleTap(MotionEvent e) {
            float current = currentScale();
            if (current > baseScale * Constants.ZOOM_DOUBLE_TAP_RESET_RATIO) {
                initialized = false;
                fitCenter();
            } else {
                matrix.postScale(Constants.ZOOM_DOUBLE_TAP_SCALE, Constants.ZOOM_DOUBLE_TAP_SCALE, e.getX(), e.getY());
                setImageMatrix(matrix);
                applyBounds();
            }
            return true;
        }
    }
}
