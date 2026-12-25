// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

/** A LED placed on the layout canvas. Its number is its position in the strip. */
public class Led {
    public int x;
    public int y;

    public Led(int x, int y) {
        this.x = x;
        this.y = y;
    }
}
