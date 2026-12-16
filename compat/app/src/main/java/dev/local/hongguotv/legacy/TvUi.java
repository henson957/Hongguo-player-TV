// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.EditText;
import android.widget.Toast;
import android.widget.TextView;

final class TvUi {
    static final int BLACK = 0xff101014;
    static final int SIDE = 0xff17171d;
    static final int PANEL = 0xff272730;
    static final int DIALOG = 0xff1a1a22;
    static final int PRIMARY = 0xffff2f62;
    static final int ACCENT = 0xffff4779;
    static final int FOCUS = 0xffff86aa;
    static final int MUTED = 0xffaaaabb;
    static final int HINT = 0xff888899;
    final Context context;
    private final float unit;

    TvUi(Context context) {
        this.context = context;
        android.util.DisplayMetrics m = context.getResources().getDisplayMetrics();
        unit = Math.min(m.widthPixels / 1280f, m.heightPixels / 720f);
    }

    int px(int size) { return Math.max(1, Math.round(size * unit)); }

    void notice(String message) { Toast.makeText(context, message, Toast.LENGTH_SHORT).show(); }

    TextView text(String label, int size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(label);
        view.setTextColor(color);
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(size));
        view.setIncludeFontPadding(false);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    TextView button(String label, Runnable action) {
        return button(label, 18, PANEL, 8, false, action);
    }

    TextView primary(String label, Runnable action) {
        return button(label, 18, PRIMARY, 9, true, action);
    }

    TextView button(String label, int size, int color, int radius, boolean bold, Runnable action) {
        TextView view = text(label, size, Color.WHITE, bold);
        view.setGravity(Gravity.CENTER);
        view.setPadding(px(14), 0, px(14), 0);
        view.setSingleLine(true);
        view.setBackgroundDrawable(focus(color, radius));
        view.setFocusable(true);
        if (action != null) view.setOnClickListener(v -> action.run());
        return view;
    }

    TextView chip(String label, boolean selected, Runnable action) {
        TextView view = button(label, 16, Color.TRANSPARENT, 22, false, action);
        view.setTextColor(new ColorStateList(new int[][] {
            new int[] {android.R.attr.state_focused}, new int[] {android.R.attr.state_selected}, new int[0]
        }, new int[] {Color.WHITE, ACCENT, MUTED}));
        view.setSelected(selected);
        return view;
    }

    EditText field(String hint, String value) {
        EditText field = new EditText(context);
        field.setSingleLine(true);
        field.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(17));
        field.setTextColor(Color.WHITE);
        field.setHintTextColor(0xff797986);
        field.setPadding(px(16), 0, px(16), 0);
        field.setHint(hint);
        field.setText(value);
        field.setSelection(field.length());
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[] {android.R.attr.state_focused}, rounded(0xff19191f, FOCUS, 9));
        background.addState(new int[0], rounded(0xff19191f, 0xff383842, 9));
        field.setBackgroundDrawable(background);
        return field;
    }

    StateListDrawable focus(int normal) {
        return focus(normal, 8);
    }

    StateListDrawable focus(int normal, int radius) {
        StateListDrawable result = new StateListDrawable();
        result.addState(new int[] {-android.R.attr.state_enabled}, rounded(normal, 0, radius));
        result.addState(new int[] {android.R.attr.state_focused}, rounded(0xff492036, FOCUS, radius));
        result.addState(new int[] {android.R.attr.state_selected}, rounded(0xff3a1c29, radius == 22 ? PRIMARY : 0, radius));
        result.addState(new int[0], rounded(normal, 0, radius));
        return result;
    }

    StateListDrawable posterFocus() {
        StateListDrawable result = new StateListDrawable();
        result.addState(new int[] {android.R.attr.state_focused}, rounded(Color.TRANSPARENT, FOCUS, 10));
        result.addState(new int[0], new ColorDrawable(Color.TRANSPARENT));
        return result;
    }

    GradientDrawable rounded(int color, int stroke, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(px(radius));
        if (stroke != 0) background.setStroke(px(stroke == FOCUS ? 3 : 1), stroke);
        return background;
    }

    Dialog modal(LinearLayout content) {
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams attributes = window.getAttributes();
        attributes.dimAmount = .78f;
        window.setAttributes(attributes);
        content.setBackgroundDrawable(rounded(DIALOG, 0xff34323e, 18));
        content.setPadding(px(34), px(30), px(34), px(30));
        dialog.setContentView(content);
        return dialog;
    }

    void open(Dialog dialog, int width) {
        dialog.show();
        dialog.getWindow().setLayout(px(width), -2);
    }

    void action(LinearLayout row, View view, int width, int height, int gap) {
        LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(width > 0 ? px(width) : -2, px(height));
        if (gap > 0 && row.getChildCount() != 0) slot.leftMargin = px(gap);
        row.addView(view, slot);
    }

    void heading(LinearLayout column, String title, int size, int gap) {
        TextView text = text(title, size, Color.WHITE, true);
        LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(-1, -2);
        slot.bottomMargin = px(gap);
        column.addView(text, slot);
    }

    Poster poster(String title) { return new Poster(context, title); }

    final class Poster extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF bounds = new RectF();
        private final String title;
        private Bitmap photo;
        private BitmapShader shader;

        Poster(Context context, String title) { super(context); this.title = title; }

        void image(Bitmap value) {
            photo = value;
            shader = new BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            fitImage();
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            bounds.set(0, 0, w, h);
            fitImage();
        }

        private void fitImage() {
            if (photo == null) return;
            float scale = Math.max(getWidth() / (float) photo.getWidth(), getHeight() / (float) photo.getHeight());
            Matrix matrix = new Matrix();
            matrix.setScale(scale, scale);
            matrix.postTranslate((getWidth() - photo.getWidth() * scale) / 2, (getHeight() - photo.getHeight() * scale) / 2);
            shader.setLocalMatrix(matrix);
        }

        @Override protected void onDraw(Canvas canvas) {
            paint.setColor(0xff292332);
            paint.setShader(shader);
            canvas.drawRoundRect(bounds, px(10), px(10), paint);
            paint.setShader(null);
            if (photo == null) {
                paint.setColor(MUTED);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(px(16));
                int length = paint.breakText(title, true, getWidth() - px(24), null);
                if (length > 0) canvas.drawText(title.substring(0, length), getWidth() / 2f, getHeight() / 2f, paint);
            }
        }
    }

    LinearLayout column() {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    LinearLayout row() {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        return layout;
    }

    static String message(Throwable error, String fallback) {
        String value = error.getMessage();
        if (value == null || value.length() == 0 || value.indexOf("://") >= 0) return fallback;
        return value.substring(0, Math.min(150, value.length()));
    }
}
