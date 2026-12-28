/*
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

package uk.org.okapibarcode.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

public class GridMatrixTest {

    @Test
    public void testReportedInput() {
        GridMatrix symbol = new GridMatrix();
        symbol.setContent("Grid Matrix 123");
        assertEquals("Grid Matrix 123", symbol.getContent());
        assertTrue(symbol.getWidth() > 0);
    }

    @Test
    public void testEmptyContent() {
        GridMatrix symbol = new GridMatrix();
        assertThrows(OkapiInputException.class, () -> symbol.setContent(""));
        symbol.setEmptyContentAllowed(true);
        symbol.setContent("");
        assertEquals("", symbol.getContent());
        assertEquals(18, symbol.getWidth());
    }

    @Test
    public void testChineseChunkBoundaries() throws Exception {
        GridMatrix symbol = new GridMatrix();
        Method method = GridMatrix.class.getDeclaredMethod("calcChineseLength", int.class, int.class);
        method.setAccessible(true);
        symbol.inputData = new int[] { 13, 10, '1', '2', '3', '4', '9' };
        assertEquals(0, method.invoke(symbol, 0, 0));
        assertEquals(13, method.invoke(symbol, 0, 1));
        assertEquals(13, method.invoke(symbol, 0, 2));
        assertEquals(26, method.invoke(symbol, 0, 3));
        assertEquals(26, method.invoke(symbol, 0, 4));
        assertEquals(13, method.invoke(symbol, 2, 1));
        assertEquals(13, method.invoke(symbol, 2, 2));
        assertEquals(26, method.invoke(symbol, 2, 3));
        assertEquals(13, method.invoke(symbol, 6, 1));
        symbol.inputData = new int[] { 13 };
        assertEquals(13, method.invoke(symbol, 0, 1));
    }

    @Test
    public void testChinesePairsAndLineEndings() {
        GridMatrix symbol = new GridMatrix();
        symbol.setContent("\u4e2d12\u4e2dA");
        assertTrue(symbol.getEncodeInfo().contains("CHIN 4560 8045 4560 UPPR "));
        symbol.setContent("\u4e2d\r\n\u4e2dA");
        assertTrue(symbol.getEncodeInfo().contains("CHIN 4560 7776 4560 UPPR "));
    }

    @Test
    public void testMaximumLayers() {
        GridMatrix symbol = new GridMatrix();
        symbol.setPreferredEccLevel(5);
        char[] withinLimit = new char[1400];
        Arrays.fill(withinLimit, '1');
        symbol.setContent(new String(withinLimit));
        assertEquals(162, symbol.getWidth());

        char[] tooLong = new char[1900];
        Arrays.fill(tooLong, '1');
        OkapiInputException ex = assertThrows(OkapiInputException.class, () -> symbol.setContent(new String(tooLong)));
        assertEquals("Input data too long", ex.getMessage());
    }
}
