"""The in-call keyboard composer has separate themed input and action capsules."""
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'
CALL = (ROOT / 'GroupCallActivity.java').read_text()

def test_material_composer_is_inset_and_separates_input_and_action():
    assert 'CALL_COMPOSER_SIDE = 14' in CALL and 'CALL_COMPOSER_GAP = 6' in CALL
    assert 'CALL_COMPOSER_BOTTOM = 6' in CALL
    assert 'final boolean materialComposer = materialCallPalette != null;' in CALL
    assert 'materialComposer ? CALL_COMPOSER_ACTION + CALL_COMPOSER_GAP : 48' in CALL
    assert 'composerRtl ? actionSlot : 0' in CALL and 'composerRtl ? 0 : actionSlot' in CALL
    assert 'materialComposer ? CALL_COMPOSER_SIDE : 0' in CALL
    draw = java_block(CALL, 'protected void dispatchDraw(@NonNull Canvas canvas)', after='callMessageEnterUnderContainer = new FrameLayout(context)')
    assert 'tmpRect3.left = callMessageEnterContainer.getX() + callMessageEnterView.getLeft()' in draw
    assert 'tmpRect3.right = tmpRect3.left + callMessageEnterView.getMeasuredWidth()' in draw
    assert 'canvas.drawRoundRect(tmpRect3, radius, radius, backgroundPaint)' in draw
    assert 'materialCallPalette.surface()' in draw
    assert 'renderNodeBlur' in draw  # unchanged classic blur

def test_send_hide_keep_native_callbacks_and_use_pack_icons():
    assert 'icons.getDrawable(R.drawable.ic_upward).mutate()' in CALL
    assert 'callMessageHideButton.setRotation(180f)' in CALL
    assert 'icons.getDrawable(R.drawable.ic_send).mutate()' in CALL
    assert 'callMessageHideButton.setBackground(MaterialCallStyle.control(24, materialCallPalette.surface(), materialCallPalette.foreground()))' in CALL
    assert 'callMessageSendButton.setBackground(MaterialCallStyle.control(24, materialCallPalette.highlight(), materialCallPalette.onHighlight()))' in CALL
    assert 'callMessageHideButton.setOnClickListener(v -> hideKeyboardOrEmojiView());' in CALL
    send = java_block(CALL, 'callMessageSendButton.setOnClickListener(v ->')
    assert 'getEntities(message, true)' in send and 'sendGroupCallMessage(toSend)' in send
    buttons = java_block(CALL, 'private void checkGroupCallUiPositions_SendButton()')
    assert 'callMessageHideButton.setClickable(f > 0.9f)' in buttons
    assert 'callMessageSendButton.setClickable((1f - f) > 0.9f)' in buttons
    assert 'input.setMinHeight(dp(CALL_COMPOSER_ACTION))' in CALL
    assert 'input.setTextColor(materialCallPalette.foreground())' in CALL
    assert 'input.setCursorColor(materialCallPalette.highlight())' in CALL
    assert 'emojiParams.gravity = Gravity.BOTTOM | (rtl ? Gravity.RIGHT : Gravity.LEFT)' in CALL

def test_reactions_and_messages_follow_keyboard_and_measured_field():
    enter = java_block(CALL, 'private void checkGroupCallUiPositions_EnterView()')
    assert '-windowInsetsStateHolder.getAnimatedMaxBottomInset() + containerView.getPaddingBottom()' in enter
    reactions = java_block(CALL, 'private void checkGroupCallUiPositions_ReactionsLayout()')
    assert 'Math.max(dp(CALL_COMPOSER_ACTION), animatorMessageInputHeight.getFactor())' in reactions
    assert 'dp(CALL_COMPOSER_BOTTOM + 10)' in reactions
    messages = java_block(CALL, 'private void checkGroupCallUiPositions_MessagesList()')
    assert 'materialCallPalette == null ? 0 : dp(CALL_COMPOSER_BOTTOM)' in messages
    assert 'windowInsetsStateHolder.getAnimatedKeyboardVisibility()' in messages
    assert 'callMessageEnterView.setFilters(new InputFilter[]' in CALL
