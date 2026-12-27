package dev.huecoder.md3agent.system.server;

import android.graphics.Bitmap;
import android.view.Surface;

interface IPhoneServer {
    void destroy() = 16777114;

    void own(IBinder owner) = 1;

    byte[] read(int displayId, boolean everything) = 2;

    byte[] node(int id) = 3;

    boolean act(int id, int action, String text) = 4;

    boolean stroke(int displayId, in int[] points, long durationMs, long holdMs, int times) = 5;

    oneway void pointer(int displayId, int action, float x, float y) = 6;

    boolean key(int displayId, int code) = 7;

    boolean global(int action) = 8;

    String start(int displayId, String intentUri) = 9;

    Bitmap screenshot() = 10;

    int openDisplay(in Surface surface, int width, int height, int dpi) = 11;

    void closeDisplay(int displayId) = 12;

    void keyboard(int displayId, boolean onDisplay) = 13;

    int[] displaysShowing(String packageName) = 14;

    List<String> tasks(int displayId) = 15;

    void moveTask(int taskId, int displayId) = 16;

    void focusTask(int taskId) = 17;
}
