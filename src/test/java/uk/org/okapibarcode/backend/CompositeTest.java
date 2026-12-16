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

package uk.org.okapibarcode.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.awt.Font;

import org.junit.jupiter.api.Test;

import uk.org.okapibarcode.backend.Composite.CompositeMode;

/**
 * {@link Composite} tests that can't be run via the {@link SymbolTest}.
 */
public class CompositeTest {

    @Test
    public void testModeUsed() {

        Composite composite = new Composite();
        composite.setLinearContent("[01]12345123451234");
        assertEquals(CompositeMode.CC_A, composite.getPreferredMode());
        assertNull(composite.getModeUsed());

        composite.setContent("[90]123X");
        assertEquals(CompositeMode.CC_A, composite.getModeUsed());

        composite.setContent("[4313]1234567890123456789012345678901234567890123456789012");
        assertEquals(CompositeMode.CC_A, composite.getModeUsed());

        composite.setContent("[4313]12345678901234567890123456789012345678901234567890123");
        assertEquals(CompositeMode.CC_B, composite.getModeUsed());

        composite.setPreferredMode(CompositeMode.CC_C);
        composite.setContent("[90]123X");
        assertEquals(CompositeMode.CC_C, composite.getModeUsed());
    }

    @Test
    public void testCustomFont() {

        Font font = SymbolTest.DEJA_VU_SANS.deriveFont(50f);
        String linear = "[01]12345123451234";
        String content = "[90]123X";

        Composite baseline = new Composite();
        baseline.setLinearContent(linear);
        baseline.setContent(content);

        Composite composite1 = new Composite();
        composite1.setFontName(font.getName());
        composite1.setFontSize(font.getSize());
        composite1.setLinearContent(linear);
        composite1.setContent(content);

        Composite composite2 = new Composite();
        composite2.setFont(font);
        composite2.setLinearContent(linear);
        composite2.setContent(content);

        assertEquals(composite1.getTexts(), composite2.getTexts());
        assertEquals(composite1.getHeight(), composite2.getHeight());

        assertNotEquals(composite1.getTexts(), baseline.getTexts());
        assertNotEquals(composite1.getHeight(), baseline.getHeight());
    }
}
