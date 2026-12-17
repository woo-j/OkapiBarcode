/*
 * Copyright 2026 Daniel Gredler
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.org.okapibarcode.util;

import uk.org.okapibarcode.graphics.Rectangle;

/**
 * An index of rectangles, keyed by their x-positions. This class allows us to avoid the extra boxing
 * and memory overhead of a {@code Map< Double, Rectangle>}.
 *
 * @see Rectangle
 */
public final class RectangleIndex {

    private Rectangle[] table;
    private int size;

    /**
     * Returns the last rectangle added at the specified x-position, or {@code null} if there isn't one.
     *
     * @return the last rectangle added at the specified x-position, or {@code null} if there isn't one
     */
    public Rectangle get(double x) {
        return table == null ? null : table[find(x)];
    }

    /**
     * Adds the specified rectangle, replacing any existing rectangle at the same x-position.
     *
     * @param rect the rectangle to add
     */
    public void put(Rectangle rect) {
        if (table == null) {
            table = new Rectangle[64];
        }
        int i = find(rect.x);
        if (table[i] == null) {
            size++;
        }
        table[i] = rect;
        if (size > table.length / 2) {
            grow();
        }
    }

    /**
     * Removes all rectangles.
     */
    public void clear() {
        table = null;
        size = 0;
    }

    /**
     * Returns the index of the rectangle at the specified x-position, or of the empty slot where it belongs.
     * Uses Fibonacci hashing, which behaved well during testing using the types of x-positions that this
     * class is likely to see (usually whole numbers, usually relatively evenly spaced, and usually in the
     * range of 0 to 1,000).
     *
     * @return the index of the rectangle at the specified x-position, or of the empty slot where it belongs
     */
    private int find(double x) {
        long hash = Double.doubleToLongBits(x) * 0x9E3779B97F4A7C15L;
        int mask = table.length - 1;
        int i = (int) (hash >>> Long.numberOfLeadingZeros(mask));
        while (table[i] != null && table[i].x != x) {
            i = (i + 1) & mask;
        }
        return i;
    }

    /**
     * Grows the rectangle table by doubling its size.
     */
    private void grow() {
        Rectangle[] old = table;
        table = new Rectangle[old.length * 2];
        for (Rectangle rect : old) {
            if (rect != null) {
                table[find(rect.x)] = rect;
            }
        }
    }
}
