package com.shangban.gogogo.joystick;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import com.shangban.gogogo.R;

import java.util.ArrayList;
import java.util.List;

public class ButtonView extends LinearLayout {
    private ButtonViewClickListener mListener;
    private boolean isCenter = true;
    private ImageButton btnCenter;
    private final List<ImageButton> mDirectionButtons = new ArrayList<>();
    private final Context mContext;

    public ButtonView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        mContext = context;
        LayoutInflater.from(context).inflate(R.layout.joystick_button, this);
        initButtonView();
    }

    public ButtonView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mContext = context;
        LayoutInflater.from(context).inflate(R.layout.joystick_button, this);
        initButtonView();
    }

    public ButtonView(Context context) {
        super(context);
        mContext = context;
        LayoutInflater.from(context).inflate(R.layout.joystick_button, this);
        initButtonView();
    }

    private void initButtonView() {
        btnCenter = findViewById(R.id.btn_center);
        btnCenter.setOnClickListener(view -> {
            if (!isCenter) {
                isCenter = true;
                btnCenter.setImageResource(R.drawable.ic_lock_close);
                btnCenter.setColorFilter(getResources().getColor(R.color.colorAccent, mContext.getTheme()));
            } else {
                isCenter = false;
                btnCenter.setImageResource(R.drawable.ic_lock_open);
                btnCenter.setColorFilter(getResources().getColor(R.color.black, mContext.getTheme()));

                // 关闭居中时，复位所有方向按钮
                for (ImageButton b : mDirectionButtons) {
                    b.setColorFilter(getResources().getColor(R.color.black, mContext.getTheme()));
                    b.setTag(Boolean.FALSE);
                }
                if (mListener != null) {
                    mListener.clickAngleInfo(false, 0, 0);
                }
            }
        });
        /* 默认 */
        isCenter = true;
        btnCenter.setColorFilter(getResources().getColor(R.color.colorAccent, mContext.getTheme()));

        setupDirectionButton(R.id.btn_north, 90, R.drawable.ic_up);
        setupDirectionButton(R.id.btn_south, 270, R.drawable.ic_down);
        setupDirectionButton(R.id.btn_west, 180, R.drawable.ic_left);
        setupDirectionButton(R.id.btn_east, 0, R.drawable.ic_right);
        setupDirectionButton(R.id.btn_north_east, 45, R.drawable.ic_right_up);
        setupDirectionButton(R.id.btn_south_east, 315, R.drawable.ic_right_down);
        setupDirectionButton(R.id.btn_north_west, 135, R.drawable.ic_left_up);
        setupDirectionButton(R.id.btn_south_west, 225, R.drawable.ic_left_down);
    }

    // 统一设置 8 个方向按钮的点击逻辑，消除大量重复代码
    private void setupDirectionButton(int btnId, int angle, int icResId) {
        ImageButton btn = findViewById(btnId);
        mDirectionButtons.add(btn);
        btn.setOnClickListener(view -> {
            if (isCenter) {
                boolean active = Boolean.TRUE.equals(btn.getTag());
                if (!active) {
                    // 激活当前方向：复位其它方向按钮，高亮当前
                    for (ImageButton b : mDirectionButtons) {
                        if (b != btn) {
                            b.setColorFilter(getResources().getColor(R.color.black, mContext.getTheme()));
                            b.setTag(Boolean.FALSE);
                        }
                    }
                    btn.setColorFilter(getResources().getColor(R.color.colorAccent, mContext.getTheme()));
                    btn.setTag(Boolean.TRUE);
                    if (mListener != null) {
                        mListener.clickAngleInfo(true, angle, 1);
                    }
                } else {
                    // 取消激活
                    btn.setImageResource(icResId);
                    btn.setTag(Boolean.FALSE);
                    if (mListener != null) {
                        mListener.clickAngleInfo(false, angle, 0);
                    }
                }
            } else {
                if (mListener != null) {
                    mListener.clickAngleInfo(false, angle, 1);
                }
            }
        });
    }

    public void setListener(ButtonViewClickListener mListener) {
        this.mListener = mListener;
    }

    public interface ButtonViewClickListener {
        /**
         * 点击的角度信息
         */
        void clickAngleInfo(boolean auto, double angle, double r);
    }
}
