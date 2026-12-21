package com.limelight.mltouch;

/**
 * ML Touch: what the touch layers send to the PC. Implemented by Game on top of NvConnection.
 */
public interface MLInput {
    byte MOUSE_LEFT = 0x01;   // same values as MouseButtonPacket
    byte MOUSE_MIDDLE = 0x02;
    byte MOUSE_RIGHT = 0x03;

    /** Windows virtual key code, with the modifier flags (KeyboardPacket.MODIFIER_*) held at that moment */
    void key(int vk, boolean down, byte modifiers);

    void mouseButton(byte button, boolean down);

    void mouseMove(int dx, int dy);

    /** A point in the coordinates of the full-screen game layout */
    void mousePosition(float x, float y);

    /** Custom gamepad keys: buttons (ControllerPacket flags) and triggers, controller 0 */
    void pad(int buttons, byte leftTrigger, byte rightTrigger);

    void toggleKeyboard();

    // ---- The stream itself (side bar) ----

    /** width, height, fps, bitrate in kbps of the running stream */
    int[] streamInfo();

    void endStream();

    /** Saves the new picture settings, ends this stream and starts it again with them */
    void reconnect(int width, int height, int fps, int kbps);

    /** The 性能显示 box: which lines (MLSettings.perfMask), 0 = hidden */
    void showPerf(int mask);

    /** The control mode in use (MLSettings.MODE_*, never MODE_FOLLOW) */
    int touchMode();

    /** The time / battery line at the top left is shown: the performance box moves below it */
    void statusLineShown(boolean on);

    /** Asks the PC helper for the state of the PC's screen (in the background) */
    void fetchPcStatus(MLPcStatus.Callback callback);

    /** The PC's own resolution (last known, else 1920x1080) */
    int[] pcSize();

    /** Switches the control mode live, no reconnect (any key-layer mode = the key layer used last) */
    void switchTouchMode(int mode);
}
