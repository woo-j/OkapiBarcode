/*
 * Copyright 2015 Daniel Gredler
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
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * {@link MaxiCode} tests that can't be run via the {@link SymbolTest}.
 */
public class MaxiCodeTest {

    @Test
    public void testHumanReadableHeight() {
        MaxiCode maxicode = new MaxiCode();
        maxicode.setMode(4);
        maxicode.setContent("ABC");
        assertEquals(0, maxicode.getHumanReadableHeight());
    }

    @Test
    public void testPrimaryMessageGettersOutsideModes2And3() {
        for (int mode : new int[] { 4, 5, 6 }) {
            MaxiCode maxicode = new MaxiCode();
            maxicode.setMode(mode);
            maxicode.setContent("ABC");
            OkapiInputException e1 = assertThrows(OkapiInputException.class, maxicode::getPostalCode);
            OkapiInputException e2 = assertThrows(OkapiInputException.class, maxicode::getCountry);
            OkapiInputException e3 = assertThrows(OkapiInputException.class, maxicode::getService);
            assertEquals("Postal code is not available for MaxiCode mode: " + mode, e1.getMessage());
            assertEquals("Country is not available for MaxiCode mode: " + mode, e2.getMessage());
            assertEquals("Service is not available for MaxiCode mode: " + mode, e3.getMessage());
        }
    }
}
