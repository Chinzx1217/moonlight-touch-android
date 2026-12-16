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
    // Composing text stays on the phone; only committed text goes to the PC, once.

    public interface TextSink {
        void sendText(String text);
    }

    private TextSink textSink;

    public void setTextSink(TextSink sink) {
        this.textSink = sink;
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

        private void send(CharSequence cs) {
            if (cs == null || cs.length() == 0) {
                return;
            }
            String s = cs.toString();
            // Plain ASCII goes as real key presses (works in games); anything else as text
            boolean ascii = true;
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch > 0x7E || (ch < 0x20 && ch != '\n')) {
                    ascii = false;
                    break;
                }
            }
            if (ascii) {
                KeyEvent[] events = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(s.toCharArray());
                if (events != null) {
                    for (KeyEvent e : events) {
                        super.sendKeyEvent(e);
                    }
                    return;
                }
            }
            textSink.sendText(s);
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
                super.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL));
                super.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL));
            }
            for (int i = 0; i < afterLength; i++) {
                super.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_FORWARD_DEL));
                super.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_FORWARD_DEL));
            }
            return true;
        }

        @Override
        public boolean performEditorAction(int actionCode) {
            super.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
            super.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
            return true;
        }
    }
}
