/*
 * Copyright (C) 2013 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.datetimepicker.time;

import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.Paint.*;
import android.util.*;
import android.view.*;

import com.android.datetimepicker.*;

import org.isoron.uhabits.R;
import org.isoron.uhabits.utils.StyledResources;

import java.text.*;

/**
 * Draw the two smaller AM and PM circles next to where the larger circle will be.
 */
public class AmPmCirclesView extends View {
    private static final String TAG = "AmPmCirclesView";

    // Alpha level for selected circle.
    private static final int SELECTED_ALPHA = Utils.SELECTED_ALPHA;
    private static final int SELECTED_ALPHA_THEME_DARK = Utils.SELECTED_ALPHA_THEME_DARK;

    private final Paint mPaint = new Paint();
    private int mSelectedAlpha;
    private int mUnselectedColor;
    protected int mAmPmTextColor = Color.WHITE;
    protected int mSelectedColor = Color.BLUE;
    private float mCircleRadiusMultiplier;
    private float mAmPmCircleRadiusMultiplier;
    private String mAmText;
    private String mPmText;
    private boolean mIsInitialized;

    private static final int AM = TimePickerDialog.AM;
    private static final int PM = TimePickerDialog.PM;

    private boolean mDrawValuesReady;
    private int mAmPmCircleRadius;
    private int mAmXCenter;
    private int mPmXCenter;
    private int mAmPmYCenter;
    private int mAmOrPm;
    private int mAmOrPmPressed;

    public AmPmCirclesView(Context context) {
        super(context);
        mIsInitialized = false;
    }

    public void initialize(Context context, int amOrPm) {
        if (mIsInitialized) {
            Log.e(TAG, "AmPmCirclesView may only be initialized once.");
            return;
        }

        StyledResources styledResources = new StyledResources(context);
        mUnselectedColor = styledResources.getColor(R.attr.contrast0);

        Resources res = context.getResources();
        mSelectedAlpha = SELECTED_ALPHA;
        String typefaceFamily = res.getString(R.string.sans_serif);
        Typeface tf = org.isoron.uhabits.activities.common.views.LoopA.INSTANCE.font(context, 400);
        mPaint.setTypeface(tf);
        mPaint.setAntiAlias(true);
        mPaint.setTextAlign(Align.CENTER);

        mCircleRadiusMultiplier =
                Float.parseFloat(res.getString(R.string.circle_radius_multiplier));
        mAmPmCircleRadiusMultiplier =
                Float.parseFloat(res.getString(R.string.ampm_circle_radius_multiplier));
        String[] amPmTexts = new DateFormatSymbols().getAmPmStrings();
        mAmText = amPmTexts[0];
        mPmText = amPmTexts[1];

        setAmOrPm(amOrPm);
        mAmOrPmPressed = -1;

        mIsInitialized = true;
    }

    public void setAmOrPm(int amOrPm) {
        mAmOrPm = amOrPm;
    }

    public void setAmOrPmPressed(int amOrPmPressed) {
        mAmOrPmPressed = amOrPmPressed;
    }

    /**
     * Calculate whether the coordinates are touching the AM or PM circle.
     */
    public int getIsTouchingAmOrPm(float xCoord, float yCoord) {
        if (!mDrawValuesReady) {
            return -1;
        }

        float scale = getResources().getDisplayMetrics().density;
        if (Math.abs(yCoord - mAmPmYCenter) <= 24 * scale) {
            if (Math.abs(xCoord - mAmXCenter) <= 39 * scale) return AM;
            if (Math.abs(xCoord - mPmXCenter) <= 39 * scale) return PM;
        }
        return -1;
    }

    @Override
    public void onDraw(Canvas canvas) {
        int viewWidth = getWidth();
        if (viewWidth == 0 || !mIsInitialized) {
            return;
        }

        if (!mDrawValuesReady) {
            float scale = getResources().getDisplayMetrics().density;
            mAmPmCircleRadius = (int) (22 * scale);
            mPaint.setTextSize(15 * getResources().getDisplayMetrics().scaledDensity);
            mAmPmYCenter = (int) (288 * scale);
            mAmXCenter = getWidth() / 2 - (int) (45 * scale);
            mPmXCenter = getWidth() / 2 + (int) (45 * scale);

            mDrawValuesReady = true;
        }

        float scale = getResources().getDisplayMetrics().density;
        int soft = org.isoron.uhabits.activities.common.views.LoopA.INSTANCE.color(getContext(), R.attr.routineCompleted);
        int muted = org.isoron.uhabits.activities.common.views.LoopA.INSTANCE.color(getContext(), R.attr.routineMuted);
        int active = org.isoron.uhabits.activities.common.views.LoopA.INSTANCE.color(getContext(), R.attr.routinePrimary);
        int[] centers = {mAmXCenter, mPmXCenter};
        String[] labels = {mAmText, mPmText};
        for (int index = 0; index < 2; index++) {
            boolean selected = mAmOrPm == index || mAmOrPmPressed == index;
            mPaint.setAlpha(255); mPaint.setColor(selected ? soft : android.graphics.Color.TRANSPARENT);
            canvas.drawRoundRect(centers[index] - 39 * scale, mAmPmYCenter - 22 * scale, centers[index] + 39 * scale, mAmPmYCenter + 22 * scale, 10 * scale, 10 * scale, mPaint);
            mPaint.setColor(selected ? active : muted);
            mPaint.setTypeface(org.isoron.uhabits.activities.common.views.LoopA.INSTANCE.font(getContext(), selected ? 600 : 400));
            int baseline = mAmPmYCenter - (int) (mPaint.descent() + mPaint.ascent()) / 2;
            canvas.drawText(labels[index], centers[index], baseline, mPaint);
        }
    }
}
