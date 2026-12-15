package io.github.adkiller.ui;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.StateListAnimator;
import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.animation.PathInterpolator;

/** Native pressed state follows the pointer; cancellation releases it. System reduced motion is respected. */
final class UiMotion {
    private UiMotion() {}
    static void touch(View view) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE); mask.setCornerRadius(24 * view.getResources().getDisplayMetrics().density);
        view.setForeground(new RippleDrawable(ColorStateList.valueOf(0x16176D59), null, mask));
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        StateListAnimator states = new StateListAnimator();
        states.addState(new int[]{android.R.attr.state_pressed}, scale(view, .98f, 90));
        states.addState(new int[]{}, scale(view, 1f, 180));
        view.setStateListAnimator(states);
    }
    private static ObjectAnimator scale(View view, float scale, long duration) {
        ObjectAnimator animator = ObjectAnimator.ofPropertyValuesHolder(view,
                PropertyValuesHolder.ofFloat(View.SCALE_X, scale), PropertyValuesHolder.ofFloat(View.SCALE_Y, scale));
        animator.setDuration(duration); animator.setInterpolator(new PathInterpolator(.2f, .8f, .2f, 1f));
        return animator;
    }
    static void enter(View view, float distance) {
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        view.setAlpha(0); view.setTranslationY(distance);
        view.animate().alpha(1).translationY(0).setDuration(180)
                .setInterpolator(new PathInterpolator(.2f, .8f, .2f, 1f)).start();
    }
}
