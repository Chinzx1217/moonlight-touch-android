package com.limelight.ui;

import android.annotation.TargetApi;
import android.content.Context;
import android.util.AttributeSet;
import android.text.InputType;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

public class StreamView extends SurfaceView {
    private double desiredAspectRatio;
    private InputCallbacks inputCallbacks;

    public void setDesiredAspectRatio(double aspectRatio) {
        this.desiredAspectRatio = aspectRatio;
    }

    public void setInputCallbacks(InputCallbacks callbacks) {
        this.inputCallbacks = callbacks;
    }

    public StreamView(Context context) {
        super(context);
    }

    public StreamView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public StreamView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public StreamView(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // If no fixed aspect ratio has been provided, simply use the default onMeasure() behavior
        if (desiredAspectRatio == 0) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            return;
        }

        // Based on code from: https://www.buzzingandroid.com/2012/11/easy-measuring-of-custom-views-with-specific-aspect-ratio/
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int heightSize = MeasureSpec.getSize(heightMeasureSpec);

        int measuredHeight, measuredWidth;
        if (widthSize > heightSize * desiredAspectRatio) {
            measuredHeight = heightSize;
            measuredWidth = (int)(measuredHeight * desiredAspectRatio);
        } else {
            measuredWidth = widthSize;
            measuredHeight = (int)(measuredWidth / desiredAspectRatio);
        }

        setMeasuredDimension(measuredWidth, measuredHeight);
    }

    @Override
    public boolean onKeyPreIme(int keyCode, KeyEvent event) {
        // This callbacks allows us to override dumb IME behavior like when
        // Samsung's default keyboard consumes Shift+Space.
        if (inputCallbacks != null) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (inputCallbacks.handleKeyDown(event)) {
                    return true;
                }
            }
            else if (event.getAction() == KeyEvent.ACTION_UP) {
                if (inputCallbacks.handleKeyUp(event)) {
                    return true;
                }
            }
        }

        return super.onKeyPreIme(keyCode, event);
    }

    public interface InputCallbacks {
        boolean handleKeyUp(KeyEvent event);
        boolean handleKeyDown(KeyEvent event);
    }

    // ML Touch: real text input for the soft keyboard, so Chinese (and any composing) IMEs work.
    // Composing text stays on the phone; only committed text goes to the PC, once, as text
    // (one packet: no separate key-up that a slow network could turn into auto-repeat).
    // Backspace / Delete / Enter are short key taps. Everything goes through one thread, in order.

    public interface TextSink {
        void sendText(String text);
        /** Windows virtual key code */
        void sendKey(int vk, boolean down);
    }

    private static final int VK_BACK = 0x08, VK_RETURN = 0x0D, VK_DELETE = 0x2E;

    private static final java.util.concurrent.ExecutorService TYPING =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    private TextSink textSink;

    public void setTextSink(TextSink sink) {
        this.textSink = sink;
    }

    private void queueText(final String text) {
        final TextSink sink = textSink;
        if (sink == null || text.isEmpty()) {
            return;
        }
        TYPING.execute(() -> sink.sendText(text));
    }

    private void queueKeyTap(final int vk) {
        final TextSink sink = textSink;
        if (sink == null) {
            return;
        }
        TYPING.execute(() -> {
            sink.sendKey(vk, true);
            try {
                Thread.sleep(30);
            } catch (InterruptedException ignored) {
            }
            sink.sendKey(vk, false);
        });
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return textSink != null;
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        if (textSink == null) {
            return super.onCreateInputConnection(outAttrs);
        }
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_ACTION_NONE;
        outAttrs.initialSelStart = 0;
        outAttrs.initialSelEnd = 0;
        return new MLInputConnection();
    }

    private class MLInputConnection extends BaseInputConnection {
        MLInputConnection() {
            super(StreamView.this, true);
        }

        /** Committed text: exact characters as one text event; a line break is an Enter tap */
        private void send(CharSequence cs) {
            if (cs == null || cs.length() == 0) {
                return;
            }
            String s = cs.toString();
            int from = 0;
            for (int i = 0; i < s.length(); i++) {
                if (s.charAt(i) == '\n') {
                    queueText(s.substring(from, i));
                    queueKeyTap(VK_RETURN);
                    from = i + 1;
                }
            }
            queueText(s.substring(from));
        }

        @Override
        public boolean commitText(CharSequence text, int newCursorPosition) {
            send(text);
            getEditable().clear();
            return true;
        }

        @Override
        public boolean finishComposingText() {
            // Text that was still being composed is committed as it stands
            CharSequence pending = getEditable().toString();
            getEditable().clear();
            super.finishComposingText();
            send(pending);
            return true;
        }

        @Override
        public boolean deleteSurroundingText(int beforeLength, int afterLength) {
            if (getEditable().length() > 0) {
                return super.deleteSurroundingText(beforeLength, afterLength);
            }
            for (int i = 0; i < beforeLength; i++) {
                queueKeyTap(VK_BACK);
            }
            for (int i = 0; i < afterLength; i++) {
                queueKeyTap(VK_DELETE);
            }
            return true;
        }

        @Override
        public boolean performEditorAction(int actionCode) {
            queueKeyTap(VK_RETURN);
            return true;
        }

        @Override
        public boolean sendKeyEvent(KeyEvent event) {
            // Keys the soft keyboard sends itself: Backspace / Delete / Enter become taps,
            // typed characters become text, so nothing depends on a separate key-up arriving
            int code = event.getKeyCode();
            boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
            switch (code) {
                case KeyEvent.KEYCODE_DEL:
                    if (down) {
                        queueKeyTap(VK_BACK);
                    }
                    return true;
                case KeyEvent.KEYCODE_FORWARD_DEL:
                    if (down) {
                        queueKeyTap(VK_DELETE);
                    }
                    return true;
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    if (down) {
                        queueKeyTap(VK_RETURN);
                    }
                    return true;
                default:
                    break;
            }
            int ch = event.getUnicodeChar();
            if (ch > 0 && (ch & KeyCharacterMap.COMBINING_ACCENT) == 0) {
                if (down) {
                    queueText(new String(Character.toChars(ch)));
                }
                return true;
            }
            // Arrows and other non-text keys: the normal key path
            return super.sendKeyEvent(event);
        }
    }
}
