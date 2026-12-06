package io.github.adkiller.learning;

/** API-neutral boundary: older devices must not load window screenshot platform types. */
public interface LearningController {
    boolean listening();
    String status();
    String arm();
    void onConfigChanged();
    void onWindowEvent(int type,String pkg);
    void cancel(String reason);
    void destroy();
}
