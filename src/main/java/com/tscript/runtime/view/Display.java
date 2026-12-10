package com.tscript.runtime.view;

/**
 * Shows the canvas and the turtle of a program and delivers the input events of the
 * canvas to the program's {@link EventLoop}.
 */
interface Display {

    /** Makes the view visible (e.g. selects its tab). */
    void show(View view);

    /** The content of the view changed. */
    void changed(View view);

    /** The program ended. */
    void programEnded();
}
