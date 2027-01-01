package org.telegram.ui.Components;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;

public class ChatActivityEnterTopView extends FrameLayout {

    private View replyView;
    private EditView editView;
    private boolean editMode;

    public ChatActivityEnterTopView(Context context) {
        super(context);
    }

    public void addReplyView(View replyView, LayoutParams layoutParams) {
        if (this.replyView == null) {
            addView(this.replyView = replyView, layoutParams);
        }
    }

    public void addEditView(EditView editView, LayoutParams layoutParams) {
        if (this.editView == null) {
            this.editView = editView;
            editView.setVisibility(GONE);
            addView(editView, layoutParams);
        }
    }

    public void setEditMode(boolean editMode) {
        this.editMode = editMode;
        replyView.setVisibility(editMode ? GONE : VISIBLE);
        editView.setVisibility(editMode ? VISIBLE : GONE);
    }

    public void setEditSuggestionMode(boolean editMode) {
        setEditMode(editMode);
        if (editMode) {
            replyView.setVisibility(VISIBLE);
        }
        editView.setIconOnlyForced(editMode);
        editView.buttons[0].setOnlyIconMode(editMode);
        editView.buttons[1].setOnlyIconMode(editMode);
    }

    public boolean isEditMode() {
        return editMode;
    }

    public View getReplyView() {
        return replyView;
    }

    public EditView getEditView() {
        return editView;
    }

    public static class EditView extends LinearLayout {

        private EditViewButton[] buttons = new EditViewButton[2];
        private View aiView;
        private boolean iconOnlyForced;
        private boolean compactActive;

        public EditView(Context context) {
            super(context);
        }

        public void addButton(EditViewButton button, LayoutParams layoutParams) {
            final int childCount = getChildCount();
            if (childCount < 2) {
                addView(buttons[childCount] = button, layoutParams);
            }
        }

        public EditViewButton[] getButtons() {
            return buttons;
        }

        /** The AI button can be hosted in the edit panel row so it has its own slot and hit area. */
        public void setAiView(View aiView) {
            if (this.aiView == aiView) {
                return;
            }
            this.aiView = aiView;
            requestLayout();
        }

        public View getAiView() {
            return aiView;
        }

        public void setIconOnlyForced(boolean forced) {
            if (iconOnlyForced == forced) {
                return;
            }
            iconOnlyForced = forced;
            if (forced) {
                compactActive = false;
            }
            requestLayout();
        }

        private boolean isEqualMode() {
            return app.exteraless.appearance.ChatHeaderUiHelper.isSeparateControlsStyle()
                    && buttons[0] != null && buttons[1] != null && buttons[1].getVisibility() == VISIBLE
                    && buttons[0].isEditButton();
        }

        private int aiSlotWidth() {
            if (aiView == null || aiView.getVisibility() != VISIBLE) {
                return 0;
            }
            ViewGroup.LayoutParams lp = aiView.getLayoutParams();
            int width = lp != null && lp.width > 0 ? lp.width : aiView.getMeasuredWidth();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                width += mlp.leftMargin + mlp.rightMargin;
            }
            return Math.max(0, width);
        }

        private void updateCompactMode(int available) {
            if (iconOnlyForced || available <= 0) {
                return;
            }
            if (buttons[0] == null) {
                return;
            }
            final int aiSlot = aiSlotWidth();
            final int d0 = buttons[0].desiredExpandedWidth();
            final int d1 = buttons[1] != null && buttons[1].getVisibility() == VISIBLE
                    ? buttons[1].desiredExpandedWidth() : 0;
            final boolean compact = isEqualMode()
                    ? Math.max(d0, d1) * 2 + aiSlot > available
                    : d0 + d1 + aiSlot > available;
            if (compact == compactActive) {
                return;
            }
            compactActive = compact;
            for (EditViewButton button : buttons) {
                if (button != null) {
                    button.setOnlyIconMode(compact);
                }
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            if (!iconOnlyForced && MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
                final int available = Math.max(0, MeasureSpec.getSize(widthMeasureSpec)
                        - getPaddingLeft() - getPaddingRight());
                updateCompactMode(available);
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }

        public void updateColors() {
            boolean equal = isEqualMode();
            for (EditViewButton button : buttons) {
                if (button != null) {
                    LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) button.getLayoutParams();
                    int width = equal ? 0 : LinearLayout.LayoutParams.WRAP_CONTENT;
                    float weight = equal ? 1f : 0f;
                    if (params.width != width || params.weight != weight) {
                        params.width = width;
                        params.weight = weight;
                        button.setLayoutParams(params);
                    }
                    button.setGravity(equal ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
                    button.updateColors();
                }
            }
        }
    }

    public static abstract class EditViewButton extends LinearLayout {

        private ImageView imageView;
        private TextView textView;
        private Space space;
        private boolean editButton;

        public EditViewButton(Context context) {
            super(context);
        }

        public void addImageView(ImageView imageView, LayoutParams layoutParams) {
            if (this.imageView == null) {
                addView(this.imageView = imageView, layoutParams);
            }
        }

        public void addSpaceView(Space space, LayoutParams layoutParams) {
            if (this.space == null) {
                addView(this.space = space, layoutParams);
            }
        }

        public void addTextView(TextView textView, LayoutParams layoutParams) {
            if (this.textView == null) {
                addView(this.textView = textView, layoutParams);
            }
        }

        public ImageView getImageView() {
            return imageView;
        }

        public TextView getTextView() {
            return textView;
        }

        public void setEditButton(boolean editButton) {
            this.editButton = editButton;
        }

        public boolean isEditButton() {
            return editButton;
        }

        public void setOnlyIconMode(boolean onlyIconMode) {
            if (textView != null) {
                textView.setVisibility(onlyIconMode ? GONE : VISIBLE);
            }
            if (space != null) {
                space.setVisibility(onlyIconMode ? GONE : VISIBLE);
            }
        }

        int desiredExpandedWidth() {
            int width = getPaddingLeft() + getPaddingRight();
            if (imageView != null) {
                ViewGroup.LayoutParams lp = imageView.getLayoutParams();
                width += lp != null && lp.width > 0 ? lp.width : AndroidUtilities.dp(24);
            }
            if (space != null) {
                ViewGroup.LayoutParams lp = space.getLayoutParams();
                width += lp != null && lp.width > 0 ? lp.width : AndroidUtilities.dp(10);
            }
            if (textView != null) {
                CharSequence text = textView.getText();
                if (text != null && text.length() > 0) {
                    width += (int) Math.ceil(textView.getPaint().measureText(text, 0, text.length()));
                }
            }
            return width;
        }

        public abstract void updateColors();
    }
}
