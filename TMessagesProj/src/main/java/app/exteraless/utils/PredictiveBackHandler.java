/* Copyright @exteraGram, 2022-2026. GPL v3 or later; see ADDITIONAL_TERMS.exteragram.md. */
package app.exteraless.utils;
public interface PredictiveBackHandler {
    void onBackProgress(float progress);
    void onBackCancelled();
    boolean onBackInvoked();
}
