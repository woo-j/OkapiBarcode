/*
 * Copyright 2014-2026 Robin Stuart, Daniel Gredler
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

import static uk.org.okapibarcode.util.Arrays.positionOf;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.UnsupportedCharsetException;
import java.util.Arrays;

/**
 * <p>Implements Grid Matrix bar code symbology according to AIMD014.
 *
 * <p>Grid Matrix is a square matrix symbology which can encode characters in the GB 2312-1980 and ASCII
 * character sets. It supports ECI (Extended Channel Interpretation) for encoding in alternate character
 * sets.
 *
 * @author <a href="mailto:rstuart114@gmail.com">Robin Stuart</a>
 * @author Daniel Gredler
 */
public class GridMatrix extends Symbol {

    /** From Table 7: encoding of control characters */
    private static final int[] SHIFT_SET = {
        0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0a, 0x0b, 0x0c, 0x0d, 0x0e, 0x0f, // NUL to SI
        0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18, 0x19, 0x1a, 0x1b, 0x1c, 0x1d, 0x1e, 0x1f, // DLE to US
        '!', '"', '#', '$', '%', '&', '\'', '(', ')', '*', '+', ',', '-', '.', '/', ':',
        ';', '<', '=', '>', '?', '@', '[', '\\', ']', '^', '_', '`', '{', '|', '}', '~'
    };

    /** From Table 11: data codeword capacity of each version, using the recommended error correction level */
    private static final int[] GM_RECOMMEND_CW = {
        9, 30, 59, 114, 170, 237, 315, 405, 506, 618, 741, 875, 1021
    };

    /** From Table 11: data codeword capacity of each version, using the minimum recommended error correction level */
    private static final int[] GM_MAX_CW = {
        11, 40, 89, 146, 218, 305, 405, 521, 650, 794, 953, 1125, 1313
    };

    private static final int[] GM_DATA_CODEWORDS = {
        0, 15, 13, 11, 9,
        45, 40, 35, 30, 25,
        89, 79, 69, 59, 49,
        146, 130, 114, 98, 81,
        218, 194, 170, 146, 121,
        305, 271, 237, 203, 169,
        405, 360, 315, 270, 225,
        521, 463, 405, 347, 289,
        650, 578, 506, 434, 361,
        794, 706, 618, 530, 441,
        953, 847, 741, 635, 529,
        1125, 1000, 875, 750, 625,
        1313, 1167, 1021, 875, 729
    };

    private static final int[] GM_N1 = {
        18, 50, 98, 81, 121, 113, 113, 116, 121, 126, 118, 125, 122
    };

    private static final int[] GM_B1 = {
        1, 1, 1, 2, 2, 2, 2, 3, 2, 7, 5, 10, 6
    };

    private static final int[] GM_B2 = {
        0, 0, 0, 0, 0, 1, 2, 2, 4, 0, 4, 0, 6
    };

    private static final int[] GM_EBEB = {
        /* E1 B3 E2 B4 */
        0, 0, 0, 0, // version 1
        3, 1, 0, 0,
        5, 1, 0, 0,
        7, 1, 0, 0,
        9, 1, 0, 0,
        5, 1, 0, 0, // version 2
        10, 1, 0, 0,
        15, 1, 0, 0,
        20, 1, 0, 0,
        25, 1, 0, 0,
        9, 1, 0, 0, // version 3
        19, 1, 0, 0,
        29, 1, 0, 0,
        39, 1, 0, 0,
        49, 1, 0, 0,
        8, 2, 0, 0, // version 4
        16, 2, 0, 0,
        24, 2, 0, 0,
        32, 2, 0, 0,
        41, 1, 40, 1,
        12, 2, 0, 0, // version 5
        24, 2, 0, 0,
        36, 2, 0, 0,
        48, 2, 0, 0,
        61, 1, 60, 1,
        11, 3, 0, 0, // version 6
        23, 1, 22, 2,
        34, 2, 33, 1,
        45, 3, 0, 0,
        57, 1, 56, 2,
        12, 1, 11, 3, // version 7
        23, 2, 22, 2,
        34, 3, 33, 1,
        45, 4, 0, 0,
        57, 1, 56, 3,
        12, 2, 11, 3, // version 8
        23, 5, 0, 0,
        35, 3, 34, 2,
        47, 1, 46, 4,
        58, 4, 57, 1,
        12, 6, 0, 0, // version 9
        24, 6, 0, 0,
        36, 6, 0, 0,
        48, 6, 0, 0,
        61, 1, 60, 5,
        13, 4, 12, 3, // version 10
        26, 1, 25, 6,
        38, 5, 37, 2,
        51, 2, 50, 5,
        63, 7, 0, 0,
        12, 6, 11, 3, // version 11
        24, 4, 23, 5,
        36, 2, 35, 7,
        47, 9, 0, 0,
        59, 7, 58, 2,
        13, 5, 12, 5, // version 12
        25, 10, 0, 0,
        38, 5, 37, 5,
        50, 10, 0, 0,
        63, 5, 62, 5,
        13, 1, 12, 11, // version 13
        25, 3, 24, 9,
        37, 5, 36, 7,
        49, 7, 48, 5,
        61, 9, 60, 3
    };

    private static final int[] GM_MACRO_MATRIX = {
        728, 625, 626, 627, 628, 629, 630, 631, 632, 633, 634, 635, 636, 637, 638, 639, 640, 641, 642, 643, 644, 645, 646, 647, 648, 649, 650,
        727, 624, 529, 530, 531, 532, 533, 534, 535, 536, 537, 538, 539, 540, 541, 542, 543, 544, 545, 546, 547, 548, 549, 550, 551, 552, 651,
        726, 623, 528, 441, 442, 443, 444, 445, 446, 447, 448, 449, 450, 451, 452, 453, 454, 455, 456, 457, 458, 459, 460, 461, 462, 553, 652,
        725, 622, 527, 440, 361, 362, 363, 364, 365, 366, 367, 368, 369, 370, 371, 372, 373, 374, 375, 376, 377, 378, 379, 380, 463, 554, 653,
        724, 621, 526, 439, 360, 289, 290, 291, 292, 293, 294, 295, 296, 297, 298, 299, 300, 301, 302, 303, 304, 305, 306, 381, 464, 555, 654,
        723, 620, 525, 438, 359, 288, 225, 226, 227, 228, 229, 230, 231, 232, 233, 234, 235, 236, 237, 238, 239, 240, 307, 382, 465, 556, 655,
        722, 619, 524, 437, 358, 287, 224, 169, 170, 171, 172, 173, 174, 175, 176, 177, 178, 179, 180, 181, 182, 241, 308, 383, 466, 557, 656,
        721, 618, 523, 436, 357, 286, 223, 168, 121, 122, 123, 124, 125, 126, 127, 128, 129, 130, 131, 132, 183, 242, 309, 384, 467, 558, 657,
        720, 617, 522, 435, 356, 285, 222, 167, 120, 81, 82, 83, 84, 85, 86, 87, 88, 89, 90, 133, 184, 243, 310, 385, 468, 559, 658,
        719, 616, 521, 434, 355, 284, 221, 166, 119, 80, 49, 50, 51, 52, 53, 54, 55, 56, 91, 134, 185, 244, 311, 386, 469, 560, 659,
        718, 615, 520, 433, 354, 283, 220, 165, 118, 79, 48, 25, 26, 27, 28, 29, 30, 57, 92, 135, 186, 245, 312, 387, 470, 561, 660,
        717, 614, 519, 432, 353, 282, 219, 164, 117, 78, 47, 24, 9, 10, 11, 12, 31, 58, 93, 136, 187, 246, 313, 388, 471, 562, 661,
        716, 613, 518, 431, 352, 281, 218, 163, 116, 77, 46, 23, 8, 1, 2, 13, 32, 59, 94, 137, 188, 247, 314, 389, 472, 563, 662,
        715, 612, 517, 430, 351, 280, 217, 162, 115, 76, 45, 22, 7, 0, 3, 14, 33, 60, 95, 138, 189, 248, 315, 390, 473, 564, 663,
        714, 611, 516, 429, 350, 279, 216, 161, 114, 75, 44, 21, 6, 5, 4, 15, 34, 61, 96, 139, 190, 249, 316, 391, 474, 565, 664,
        713, 610, 515, 428, 349, 278, 215, 160, 113, 74, 43, 20, 19, 18, 17, 16, 35, 62, 97, 140, 191, 250, 317, 392, 475, 566, 665,
        712, 609, 514, 427, 348, 277, 214, 159, 112, 73, 42, 41, 40, 39, 38, 37, 36, 63, 98, 141, 192, 251, 318, 393, 476, 567, 666,
        711, 608, 513, 426, 347, 276, 213, 158, 111, 72, 71, 70, 69, 68, 67, 66, 65, 64, 99, 142, 193, 252, 319, 394, 477, 568, 667,
        710, 607, 512, 425, 346, 275, 212, 157, 110, 109, 108, 107, 106, 105, 104, 103, 102, 101, 100, 143, 194, 253, 320, 395, 478, 569, 668,
        709, 606, 511, 424, 345, 274, 211, 156, 155, 154, 153, 152, 151, 150, 149, 148, 147, 146, 145, 144, 195, 254, 321, 396, 479, 570, 669,
        708, 605, 510, 423, 344, 273, 210, 209, 208, 207, 206, 205, 204, 203, 202, 201, 200, 199, 198, 197, 196, 255, 322, 397, 480, 571, 670,
        707, 604, 509, 422, 343, 272, 271, 270, 269, 268, 267, 266, 265, 264, 263, 262, 261, 260, 259, 258, 257, 256, 323, 398, 481, 572, 671,
        706, 603, 508, 421, 342, 341, 340, 339, 338, 337, 336, 335, 334, 333, 332, 331, 330, 329, 328, 327, 326, 325, 324, 399, 482, 573, 672,
        705, 602, 507, 420, 419, 418, 417, 416, 415, 414, 413, 412, 411, 410, 409, 408, 407, 406, 405, 404, 403, 402, 401, 400, 483, 574, 673,
        704, 601, 506, 505, 504, 503, 502, 501, 500, 499, 498, 497, 496, 495, 494, 493, 492, 491, 490, 489, 488, 487, 486, 485, 484, 575, 674,
        703, 600, 599, 598, 597, 596, 595, 594, 593, 592, 591, 590, 589, 588, 587, 586, 585, 584, 583, 582, 581, 580, 579, 578, 577, 576, 675,
        702, 701, 700, 699, 698, 697, 696, 695, 694, 693, 692, 691, 690, 689, 688, 687, 686, 685, 684, 683, 682, 681, 680, 679, 678, 677, 676
    };

    private static final int[] MIXED_ALPHANUM_SET = {
        '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'A', 'B', 'C', 'D',
        'E', 'F', 'G', 'H', 'I', 'J', 'K', 'L', 'M', 'N', 'O', 'P', 'Q', 'R', 'S', 'T',
        'U', 'V', 'W', 'X', 'Y', 'Z', 'a', 'b', 'c', 'd', 'e', 'f', 'g', 'h',
        'i', 'j', 'k', 'l', 'm', 'n', 'o', 'p', 'q', 'r', 's', 't', 'u', 'v',
        'w', 'x', 'y', 'z', ' '
    };

    private enum Mode {
        NULL, NUMBER, LOWER, UPPER, MIXED, CONTROL, BYTE, CHINESE
    }

    // user-specified values and settings

    private int preferredVersion;
    private int preferredEccLevel;

    // internal state calculated during encoding

    private int[] word = new int[1460];
    private boolean[] grid;

    /**
     * Creates a new instance.
     */
    public GridMatrix() {
        this.humanReadableLocation = HumanReadableLocation.NONE;
    }

    /**
     * Sets the preferred size, or "version" of the symbol according to the following
     * table. This value may be ignored if the data to be encoded does not fit into a
     * symbol of the specified size. By default there is no preferred version. If both
     * the preferred version and the preferred ECC level are set, the preferred version
     * takes precedence.
     *
     * <table>
     * <tbody>
     * <tr><th>Input</th><th>Size (modules)</th><th>Size (macromodules)</th></tr>
     * <tr><td>0    </td><td>Any size      </td><td>Any size           </td></tr>
     * <tr><td>1    </td><td>18 x 18       </td><td>3 x 3              </td></tr>
     * <tr><td>2    </td><td>30 x 30       </td><td>5 x 5              </td></tr>
     * <tr><td>3    </td><td>42 x 42       </td><td>7 x 7              </td></tr>
     * <tr><td>4    </td><td>54 x 54       </td><td>9 x 9              </td></tr>
     * <tr><td>5    </td><td>66 x 66       </td><td>11 x 11            </td></tr>
     * <tr><td>6    </td><td>78 x 78       </td><td>13 x 13            </td></tr>
     * <tr><td>7    </td><td>90 x 90       </td><td>15 x 15            </td></tr>
     * <tr><td>8    </td><td>102 x 102     </td><td>17 x 17            </td></tr>
     * <tr><td>9    </td><td>114 x 114     </td><td>19 x 19            </td></tr>
     * <tr><td>10   </td><td>126 x 126     </td><td>21 x 21            </td></tr>
     * <tr><td>11   </td><td>138 x 138     </td><td>23 x 23            </td></tr>
     * <tr><td>12   </td><td>150 x 150     </td><td>25 x 25            </td></tr>
     * <tr><td>13   </td><td>162 x 162     </td><td>27 x 27            </td></tr>
     * </tbody>
     * </table>
     *
     * @param version the symbol version
     */
    public void setPreferredVersion(int version) {
        if (version < 0 || version > 13) {
            throw new IllegalArgumentException("Invalid Grid Matrix version: " + version);
        }
        preferredVersion = version;
    }

    /**
     * Returns the preferred symbol version, or {@code 0} if there is no preference.
     *
     * @return the preferred symbol version, or {@code 0} if there is no preference
     */
    public int getPreferredVersion() {
        return preferredVersion;
    }

    /**
     * Sets the preferred amount of the symbol which should be dedicated to error
     * correction data. Values must be selected from the following table. If both
     * the preferred version and the preferred ECC level are set, the preferred
     * version takes precedence.
     *
     * <table>
     * <tbody>
     * <tr><th>Mode</th><th>Error Correction Capacity</th></tr>
     * <tr><td>0   </td><td>Calculate automatically  </td></tr>
     * <tr><td>1   </td><td>Approximately 10%        </td></tr>
     * <tr><td>2   </td><td>Approximately 20%        </td></tr>
     * <tr><td>3   </td><td>Approximately 30%        </td></tr>
     * <tr><td>4   </td><td>Approximately 40%        </td></tr>
     * <tr><td>5   </td><td>Approximately 50%        </td></tr>
     * </tbody>
     * </table>
     *
     * @param eccLevel the preferred error correction level
     */
    public void setPreferredEccLevel(int eccLevel) {
        if (eccLevel < 0 || eccLevel > 5) {
            throw new IllegalArgumentException("Invalid Grid Matrix error correction level: " + eccLevel);
        }
        preferredEccLevel = eccLevel;
    }

    /**
     * Returns the preferred error correction level, or {@code 0} if there is no preference.
     *
     * @return the preferred error correction level, or {@code 0} if there is no preference
     */
    public int getPreferredEccLevel() {
        return preferredEccLevel;
    }

    @Override
    public boolean supportsEci() {
        return true;
    }

    @Override
    protected void encode() {
        int size, modules, dark;
        int rec_layers, min_layers, layers, ecc_level;
        int cw_capacity, cw_data_capacity, cw_ecc_capacity;
        int x, y, i;
        int data_cw;

        boolean tryGb2312 = (eciModeRequested == -1 || eciModeRequested == 29);
        inputData = (tryGb2312 ? toGb2312Ints(content) : null);
        if (inputData != null) {
            eciMode = 29;
            infoLine("ECI Mode: 29");
            infoLine("ECI Charset: GB2312");
        } else {
            // GB2312 encoding didn't work, or user requested a different ECI mode
            eciProcess();
        }

        /* Build the binary bit stream */
        StringBuilder binary = encodeGridMatrixBinary();

        /* Determine the size and ECC level of the symbol */
        data_cw = binary.length() / 7;
        rec_layers = 13; // smallest version which can hold the data at the recommended ECC level
        for (i = 12; i > 0; i--) {
            if (GM_RECOMMEND_CW[i - 1] >= data_cw) {
                rec_layers = i;
            }
        }
        min_layers = 13; // smallest version which can hold the data at the minimum recommended ECC level
        for (i = 12; i > 0; i--) {
            if (GM_MAX_CW[i - 1] >= data_cw) {
                min_layers = i;
            }
        }
        if (preferredVersion != 0) {
            // use user-selected version, use highest ECC level available for that version
            layers = Math.max(preferredVersion, min_layers);
            ecc_level = 5;
            while (data_cw > GM_DATA_CODEWORDS[(5 * (layers - 1)) + (ecc_level - 1)]) {
                ecc_level--;
            }
        } else if (preferredEccLevel != 0) {
            // use user-selected ECC level, use smallest version available for that ECC level
            layers = min_layers;
            int min_ecc_level = layers == 1 ? 4 :
                                layers == 2 ? 2 : 1;
            ecc_level = Math.max(preferredEccLevel, min_ecc_level);
            while (layers <= 13 && data_cw > GM_DATA_CODEWORDS[(5 * (layers - 1)) + (ecc_level - 1)]) {
                layers++;
            }
            if (layers > 13) {
                throw OkapiInputException.inputTooLong();
            }
        } else {
            // no user preference, use version recommended by the spec and highest ECC level possible
            layers = rec_layers;
            ecc_level = 5;
            while (data_cw > GM_DATA_CODEWORDS[(5 * (layers - 1)) + (ecc_level - 1)]) {
                ecc_level--;
            }
        }

        /* Add error correction codewords */
        Arrays.fill(word, 0);
        addErrorCorrection(binary, data_cw, layers, ecc_level);

        /* Log symbol information */
        modules = 1 + (layers * 2);
        cw_capacity = 2 * modules * modules; // data + ECC
        cw_data_capacity = GM_DATA_CODEWORDS[((layers - 1) * 5) + (ecc_level - 1)];
        cw_ecc_capacity = cw_capacity - cw_data_capacity;
        infoLine("Layers: ", layers);
        infoLine("ECC Level: ", ecc_level);
        infoLine("Data Codewords: ", data_cw);
        infoLine("ECC Codewords: ", cw_ecc_capacity);
        infoLine("Grid Size: " + modules + " X " + modules);

        /* Populate the grid */
        size = 6 + (layers * 12);
        grid = new boolean[size * size];
        placeDataInGrid(modules, size);
        addLayerId(size, layers, modules, ecc_level);

        /* Add macromodule frames */
        for (x = 0; x < modules; x++) {
            dark = 1 - (x & 1);
            for (y = 0; y < modules; y++) {
                if (dark == 1) {
                    for (i = 0; i < 5; i++) {
                        grid[((y * 6) * size) + (x * 6) + i] = true;
                        grid[(((y * 6) + 5) * size) + (x * 6) + i] = true;
                        grid[(((y * 6) + i) * size) + (x * 6)] = true;
                        grid[(((y * 6) + i) * size) + (x * 6) + 5] = true;
                    }
                    grid[(((y * 6) + 5) * size) + (x * 6) + 5] = true;
                    dark = 0;
                } else {
                    dark = 1;
                }
            }
        }

        /* Copy values to symbol */
        symbolWidth = size;
        rowCount = size;
        rowHeight = new int[rowCount];
        pattern = new String[rowCount];
        StringBuilder pat = new StringBuilder(size);
        for (x = 0; x < size; x++) {
            pattern[x] = bin2pat(grid, x * size, size, pat);
            rowHeight[x] = moduleWidth;
        }
    }

    private StringBuilder encodeGridMatrixBinary() {
        /* Create a binary stream representation of the input data.
         7 sets are defined - Chinese characters, Numerals, Lower case letters, Upper case letters,
         Mixed numerals and letters, Control characters and 8-bit binary data */
        int sp, glyph = 0;
        Mode current_mode, next_mode, last_mode;
        int c1, c2, i;
        boolean withoutShift, done;
        int p = 0, ppos;
        int punt = 0;
        int number_pad_posn;
        int byte_count_posn = 0, byte_count = 0;
        int length = inputData.length;
        int[] numbuf = new int[3];
        Mode[] modeMap = calculateModeMap(length);
        StringBuilder binary = new StringBuilder();

        sp = 0;
        current_mode = Mode.NULL;
        number_pad_posn = 0;

        info("Encoding: ");

        if (readerInit) {
            binary.append("1010"); /* FNC3 - Reader Initialisation */
            info("INIT ");
        }

        if (eciMode != 29) {
            binary.append("1100"); /* ECI */
            if (eciMode >= 0 && eciMode <= 1023) {
                binary.append('0');
                for (i = 0x200; i > 0; i = i >> 1) {
                    if ((eciMode & i) != 0) {
                        binary.append('1');
                    } else {
                        binary.append('0');
                    }
                }
            } else if (eciMode >= 1024 && eciMode <= 32767) {
                binary.append("10");
                for (i = 0x4000; i > 0; i = i >> 1) {
                    if ((eciMode & i) != 0) {
                        binary.append('1');
                    } else {
                        binary.append('0');
                    }
                }
            } else if (eciMode >= 32768 && eciMode <= 811799) {
                binary.append("11");
                for (i = 0x80000; i > 0; i = i >> 1) {
                    if ((eciMode & i) != 0) {
                        binary.append('1');
                    } else {
                        binary.append('0');
                    }
                }
            }
            info("ECI ");
            infoSpace(eciMode);
        }

        while (sp < length) {

            next_mode = modeMap[sp];
            if (next_mode != current_mode) {
                switch (current_mode) {
                    case NULL:
                        switch (next_mode) {
                            case CHINESE:
                                binary.append("0001");
                                break;
                            case NUMBER:
                                binary.append("0010");
                                break;
                            case LOWER:
                                binary.append("0011");
                                break;
                            case UPPER:
                                binary.append("0100");
                                break;
                            case MIXED:
                                binary.append("0101");
                                break;
                            case BYTE:
                                binary.append("0111");
                                break;
                        }
                        break;
                    case CHINESE:
                        switch (next_mode) {
                            case NUMBER:
                                binary.append("1111111100001");
                                break; // 8161
                            case LOWER:
                                binary.append("1111111100010");
                                break; // 8162
                            case UPPER:
                                binary.append("1111111100011");
                                break; // 8163
                            case MIXED:
                                binary.append("1111111100100");
                                break; // 8164
                            case BYTE:
                                binary.append("1111111100101");
                                break; // 8165
                        }
                        break;
                    case NUMBER:
                        /* add numeric block padding value */
                        switch (p) {
                            case 1:
                                binary.insert(number_pad_posn, "10");
                                break; // 2 pad digits
                            case 2:
                                binary.insert(number_pad_posn, "01");
                                break; // 1 pad digit
                            case 3:
                                binary.insert(number_pad_posn, "00");
                                break; // 0 pad digits
                        }

                        switch (next_mode) {
                            case CHINESE:
                                binary.append("1111111011");
                                break; // 1019
                            case LOWER:
                                binary.append("1111111100");
                                break; // 1020
                            case UPPER:
                                binary.append("1111111101");
                                break; // 1021
                            case MIXED:
                                binary.append("1111111110");
                                break; // 1022
                            case BYTE:
                                binary.append("1111111111");
                                break; // 1023
                        }
                        break;
                    case LOWER:
                    case UPPER:
                        switch (next_mode) {
                            case CHINESE:
                                binary.append("11100");
                                break; // 28
                            case NUMBER:
                                binary.append("11101");
                                break; // 29
                            case LOWER:
                            case UPPER:
                                binary.append("11110");
                                break; // 30
                            case MIXED:
                                binary.append("1111100");
                                break; // 124
                            case BYTE:
                                binary.append("1111110");
                                break; // 126
                        }
                        break;
                    case MIXED:
                        switch (next_mode) {
                            case CHINESE:
                                binary.append("1111110001");
                                break; // 1009
                            case NUMBER:
                                binary.append("1111110010");
                                break; // 1010
                            case LOWER:
                                binary.append("1111110011");
                                break; // 1011
                            case UPPER:
                                binary.append("1111110100");
                                break; // 1012
                            case BYTE:
                                binary.append("1111110111");
                                break; // 1015
                        }
                        break;
                    case BYTE:
                        /* add byte block length indicator */
                        addByteCount(binary, byte_count_posn, byte_count);
                        byte_count = 0;
                        switch (next_mode) {
                            case CHINESE:
                                binary.append("0001");
                                break; // 1
                            case NUMBER:
                                binary.append("0010");
                                break; // 2
                            case LOWER:
                                binary.append("0011");
                                break; // 3
                            case UPPER:
                                binary.append("0100");
                                break; // 4
                            case MIXED:
                                binary.append("0101");
                                break; // 5
                        }
                        break;
                }

                switch (next_mode) {
                    case CHINESE:
                        info("CHIN ");
                        break;
                    case NUMBER:
                        info("NUMB ");
                        break;
                    case LOWER:
                        info("LOWR ");
                        break;
                    case UPPER:
                        info("UPPR ");
                        break;
                    case MIXED:
                        info("MIXD ");
                        break;
                    case BYTE:
                        info("BYTE ");
                        break;
                }

            }
            last_mode = current_mode;
            current_mode = next_mode;

            switch (current_mode) {
                case CHINESE:
                    done = false;
                    if (inputData[sp] > 0xff) {
                        /* GB2312 character */
                        c1 = (inputData[sp] & 0xff00) >> 8;
                        c2 = inputData[sp] & 0xff;
                        if ((c1 >= 0xa0) && (c1 <= 0xa9)) {
                            glyph = (0x60 * (c1 - 0xa1)) + (c2 - 0xa0);
                        }
                        if ((c1 >= 0xb0) && (c1 <= 0xf7)) {
                            glyph = (0x60 * (c1 - 0xb0 + 9)) + (c2 - 0xa0);
                        }
                        done = true;
                    }
                    if (!done && sp + 1 != length) {
                        if (inputData[sp] == '\r' && inputData[sp + 1] == '\n') {
                            /* EOL */
                            glyph = 7776;
                            sp++;
                            done = true;
                        }
                    }
                    if (!done && sp + 1 != length) {
                        if (inputData[sp] >= '0' &&
                            inputData[sp] <= '9' &&
                            inputData[sp + 1] >= '0' &&
                            inputData[sp + 1] <= '9') {
                            /* Two digits */
                            glyph = 8033 + (10 * (inputData[sp] - '0')) + (inputData[sp + 1] - '0');
                            sp++;
                            done = true;
                        }
                    }
                    if (!done) {
                        /* Byte value */
                        glyph = 7777 + inputData[sp];
                    }

                    infoSpace(glyph);

                    for (i = 0x1000; i > 0; i = i >> 1) {
                        if ((glyph & i) != 0) {
                            binary.append('1');
                        } else {
                            binary.append('0');
                        }
                    }
                    sp++;
                    break;

                case NUMBER:
                    if (last_mode != current_mode) {
                        /* Reserve a space for numeric digit padding value (2 bits) */
                        number_pad_posn = binary.length();
                    }
                    p = 0;
                    ppos = -1;

                    /* Numeric compression can also include certain combinations of
                     non-numeric characters */
                    numbuf[0] = '0';
                    numbuf[1] = '0';
                    numbuf[2] = '0';
                    do {
                        if (inputData[sp] >= '0' && inputData[sp] <= '9') {
                            numbuf[p] = inputData[sp];
                            p++;
                        }
                        switch (inputData[sp]) {
                            case ' ':
                            case '+':
                            case '-':
                            case '.':
                            case ',':
                                punt = inputData[sp];
                                ppos = p;
                                break;
                        }
                        if (sp + 1 < length && inputData[sp] == '\r' && inputData[sp + 1] == '\n') {
                            punt = inputData[sp];
                            sp++;
                            ppos = p;
                        }
                        sp++;
                    } while (p < 3 && sp < length && modeMap[sp] == Mode.NUMBER);

                    if (ppos != -1) {
                        switch (punt) {
                            case ' ':
                                glyph = 0;
                                break;
                            case '+':
                                glyph = 3;
                                break;
                            case '-':
                                glyph = 6;
                                break;
                            case '.':
                                glyph = 9;
                                break;
                            case ',':
                                glyph = 12;
                                break;
                            case '\r':
                                glyph = 15;
                                break;
                        }
                        glyph += ppos;
                        glyph += 1000;

                        infoSpace(glyph);

                        for (i = 0x200; i > 0; i >>= 1) {
                            if ((glyph & i) != 0) {
                                binary.append('1');
                            } else {
                                binary.append('0');
                            }
                        }
                    }

                    glyph = (100 * (numbuf[0] - '0')) + (10 * (numbuf[1] - '0')) + (numbuf[2] - '0');
                    infoSpace(glyph);

                    for (i = 0x200; i > 0; i >>= 1) {
                        if ((glyph & i) != 0) {
                            binary.append('1');
                        } else {
                            binary.append('0');
                        }
                    }
                    break;

                case BYTE:
                    if (last_mode != current_mode) {
                        /* Reserve space for byte block length indicator (9 bits) */
                        byte_count_posn = binary.length();
                    }
                    glyph = inputData[sp];
                    int bytes = (glyph > 0xFF ? 2 : 1);
                    if (byte_count + bytes > 512) {
                        /* Maximum byte block size is 512 bytes. If longer is needed then start a new block */
                        addByteCount(binary, byte_count_posn, byte_count);
                        binary.append("0111");
                        byte_count_posn = binary.length();
                        byte_count = 0;
                    }
                    if (bytes == 2) {
                        infoSpace(glyph >>> 8);
                    }
                    infoSpace(glyph & 0xFF);
                    int mask = (bytes == 2 ? 0x8000 : 0x80);
                    for (i = mask; i > 0; i >>= 1) {
                        if ((glyph & i) != 0) {
                            binary.append('1');
                        } else {
                            binary.append('0');
                        }
                    }
                    sp++;
                    byte_count += bytes;
                    break;

                case MIXED:
                    withoutShift = (inputData[sp] >= '0' && inputData[sp] <= '9') ||
                                   (inputData[sp] >= 'A' && inputData[sp] <= 'Z') ||
                                   (inputData[sp] >= 'a' && inputData[sp] <= 'z') ||
                                   (inputData[sp] == ' ');
                    if (withoutShift) {
                        /* Mixed Mode character */
                        glyph = positionOf(inputData[sp], MIXED_ALPHANUM_SET);
                        infoSpace(glyph);
                        for (i = 0x20; i > 0; i = i >> 1) {
                            if ((glyph & i) != 0) {
                                binary.append('1');
                            } else {
                                binary.append('0');
                            }
                        }
                    } else {
                        /* Shift Mode character */
                        binary.append("1111110110"); /* 1014 - shift indicator */
                        addShiftCharacter(binary, inputData[sp]);
                    }
                    sp++;
                    break;

                case UPPER:
                    withoutShift = (inputData[sp] >= 'A' && inputData[sp] <= 'Z') ||
                                   (inputData[sp] == ' ');
                    if (withoutShift) {
                        /* Upper Case character */
                        glyph = positionOf(inputData[sp], MIXED_ALPHANUM_SET) - 10;
                        if (glyph == 52) {
                            // Space character
                            glyph = 26;
                        }
                        infoSpace(glyph);
                        for (i = 0x10; i > 0; i = i >> 1) {
                            if ((glyph & i) != 0) {
                                binary.append('1');
                            } else {
                                binary.append('0');
                            }
                        }
                    } else {
                        /* Shift Mode character */
                        binary.append("1111101"); /* 125 - shift indicator */
                        addShiftCharacter(binary, inputData[sp]);
                    }
                    sp++;
                    break;

                case LOWER:
                    withoutShift = (inputData[sp] >= 'a' && inputData[sp] <= 'z') ||
                                   (inputData[sp] == ' ');
                    if (withoutShift) {
                        /* Lower Case character */
                        glyph = positionOf(inputData[sp], MIXED_ALPHANUM_SET) - 36;
                        infoSpace(glyph);
                        for (i = 0x10; i > 0; i = i >> 1) {
                            if ((glyph & i) != 0) {
                                binary.append('1');
                            } else {
                                binary.append('0');
                            }
                        }
                    } else {
                        /* Shift Mode character */
                        binary.append("1111101"); /* 125 - shift indicator */
                        addShiftCharacter(binary, inputData[sp]);
                    }
                    sp++;
                    break;
            }

            if (binary.length() > 9191) {
                throw OkapiInputException.inputTooLong();
            }
        }

        infoLine();

        if (current_mode == Mode.NUMBER) {
            /* add numeric block padding value */
            switch (p) {
                case 1:
                    binary.insert(number_pad_posn, "10");
                    break; // 2 pad digits
                case 2:
                    binary.insert(number_pad_posn, "01");
                    break; // 1 pad digit
                case 3:
                    binary.insert(number_pad_posn, "00");
                    break; // 0 pad digits
            }
        }

        if (current_mode == Mode.BYTE) {
            /* Add byte block length indicator */
            addByteCount(binary, byte_count_posn, byte_count);
        }

        /* Add "end of data" character */
        switch (current_mode) {
            case CHINESE:
                binary.append("1111111100000");
                break; // 8160
            case NUMBER:
                binary.append("1111111010");
                break; // 1018
            case LOWER:
            case UPPER:
                binary.append("11011");
                break; // 27
            case MIXED:
                binary.append("1111110000");
                break; // 1008
            case BYTE:
                binary.append("0000");
                break; // 0
        }

        /* Add padding bits if required */
        p = 7 - (binary.length() % 7);
        if (p == 7) {
            p = 0;
        }
        for (i = 0; i < p; i++) {
            binary.append('0');
        }

        if (binary.length() > 9191) {
            throw OkapiInputException.inputTooLong();
        }

        return binary;
    }

    /** Calculates the data types / modes for the input, as described in Annex D. */
    private Mode[] calculateModeMap(int length) {
        int i;
        int digitStart, digitLength;
        boolean digits;
        int spaceStart, spaceLength;
        boolean spaces;

        // Exit early if there is nothing to encode
        Mode[] modeMap = new Mode[length];
        if (length == 0) {
            return modeMap;
        }

        // Step 1
        // Characters in GB2312 are encoded as Chinese characters
        for (i = 0; i < length; i++) {
            modeMap[i] = Mode.NULL;
            if (inputData[i] > 0xFF) {
                modeMap[i] = Mode.CHINESE;
            }
        }

        // Consecutive <end of line> characters, if preceded by or followed
        // by Chinese characters, are encoded as Chinese characters.
        if (length >= 3) {
            i = 1;
            do {
                if (inputData[i] == '\r' && inputData[i + 1] == '\n') {
                    if (modeMap[i - 1] == Mode.CHINESE) {
                        modeMap[i] = Mode.CHINESE;
                        modeMap[i + 1] = Mode.CHINESE;
                    }
                    i += 2;
                } else {
                    i++;
                }
            } while (i < length - 1);

            i = length - 3;
            do {
                if (inputData[i] == '\r' && inputData[i + 1] == '\n') {
                    if (modeMap[i + 2] == Mode.CHINESE) {
                        modeMap[i] = Mode.CHINESE;
                        modeMap[i + 1] = Mode.CHINESE;
                    }
                    i -= 2;
                } else {
                    i--;
                }
            } while (i >= 0);
        }

        // Digit pairs between Chinese characters encode as Chinese characters.
        digits = false;
        digitLength = 0;
        digitStart = 0;
        for (i = 1; i < length; i++) {
            if (inputData[i] >= '0' && inputData[i] <= '9') {
                if (!digits) {
                    digits = true;
                    digitLength = 1;
                    digitStart = i;
                } else {
                    digitLength++;
                }
            } else if (digits) {
                if (digitLength % 2 == 0) {
                    if (modeMap[digitStart - 1] == Mode.CHINESE && modeMap[i] == Mode.CHINESE) {
                        for (int j = 0; j < digitLength; j++) {
                            modeMap[i - j - 1] = Mode.CHINESE;
                        }
                    }
                }
                digits = false;
            }
        }

        // Step 2: all characters 'a' to 'z' are lowercase
        for (i = 0; i < length; i++) {
            if (inputData[i] >= 'a' && inputData[i] <= 'z') {
                modeMap[i] = Mode.LOWER;
            }
        }

        // Step 3: all characters 'A' to 'Z' are uppercase
        for (i = 0; i < length; i++) {
            if (inputData[i] >= 'A' && inputData[i] <= 'Z') {
                modeMap[i] = Mode.UPPER;
            }
        }

        // Step 4: find consecutive <space> characters preceded or followed by uppercase or lowercase
        spaces = false;
        spaceLength = 0;
        spaceStart = 0;
        for (i = 0; i <= length; i++) {
            if (i < length && inputData[i] == ' ') {
                if (!spaces) {
                    spaces = true;
                    spaceLength = 1;
                    spaceStart = i;
                } else {
                    spaceLength++;
                }
            } else if (spaces) {
                Mode modeX = (spaceStart > 0 ? modeMap[spaceStart - 1] : Mode.NULL);
                Mode modeY = (i < length ? modeMap[i] : Mode.NULL);
                if (modeX == Mode.LOWER || modeX == Mode.UPPER) {
                    for (int j = 0; j < spaceLength; j++) {
                        modeMap[i - j - 1] = modeX;
                    }
                } else {
                    if (modeY == Mode.LOWER || modeY == Mode.UPPER) {
                        for (int j = 0; j < spaceLength; j++) {
                            modeMap[i - j - 1] = modeY;
                        }
                    }
                }
                spaces = false;
            }
        }

        // Step 5: Unassigned characters '0' to '9' are assigned as numerals.
        // Non-numeric characters in Table 6 are also assigned as numerals, if they follow the rules in 6.3.2.1:
        // each group of three digits can include only one of them, and every group needs at least one digit.
        int groupStart = 0;
        int groupDigits = 0;
        int groupOthers = 0;
        for (i = 0; i <= length; i++) {
            int c = (i < length && modeMap[i] == Mode.NULL ? inputData[i] : -1);
            boolean digit = (c >= '0' && c <= '9');
            boolean eol = (c == '\r' && i + 1 < length && inputData[i + 1] == '\n');
            boolean other = (eol || c == ' ' || c == '+' || c == '-' || c == '.' || c == ',');
            boolean isSecondOther = (other && groupOthers == 1);
            if ((!digit && !other) || (isSecondOther && groupDigits > 0)) {
                // end of the numerals, the last group can have fewer than three digits
                if (groupDigits > 0) {
                    Arrays.fill(modeMap, groupStart, i, Mode.NUMBER);
                }
                if (eol) {
                    i++;
                }
                groupStart = i + 1;
                groupDigits = 0;
                groupOthers = 0;
            } else {
                if (isSecondOther) {
                    // two non-numeric characters in a row, only the second one can be part of the group
                    groupStart = i;
                    groupOthers = 0;
                }
                if (digit) {
                    groupDigits++;
                } else {
                    groupOthers++;
                    if (eol) {
                        i++;
                    }
                }
                if (groupDigits == 3) {
                    Arrays.fill(modeMap, groupStart, i + 1, Mode.NUMBER);
                    groupStart = i + 1;
                    groupDigits = 0;
                    groupOthers = 0;
                }
            }
        }

        // Step 6: The remaining unassigned bytes are assigned as 8-bit binary
        for (i = 0; i < length; i++) {
            if (modeMap[i] == Mode.NULL) {
                modeMap[i] = Mode.BYTE;
            }
        }

        // Break into segments (with room to grow one later, if needed)
        int[] segmentLength = new int[length + 1];
        Mode[] segmentType = new Mode[length + 1];
        int[] segmentStart = new int[length + 1];
        int segmentCount = 0;
        segmentLength[0] = 1;
        segmentType[0] = modeMap[0];
        segmentStart[0] = 0;
        for (i = 1; i < length; i++) {
            if (modeMap[i] == modeMap[i - 1]) {
                segmentLength[segmentCount]++;
            } else {
                segmentCount++;
                segmentLength[segmentCount] = 1;
                segmentType[segmentCount] = modeMap[i];
                segmentStart[segmentCount] = i;
            }
        }

        // A segment can be a control segment if
        // a) It is not the start segment of the data stream
        // b) All characters are control characters
        // c) The length of the segment is no more than 3
        // d) The previous segment is not Chinese
        if (segmentCount >= 1) {
            for (i = 1; i <= segmentCount; i++) { // (a)
                if (segmentLength[i] <= 3 && segmentType[i - 1] != Mode.CHINESE) { // (c) and (d)
                    boolean controlLatch = true;
                    for (int j = 0; j < segmentLength[i]; j++) {
                        boolean ctrl = (Arrays.binarySearch(SHIFT_SET, inputData[segmentStart[i] + j]) >= 0);
                        if (!ctrl) {
                            // This character is not a control character
                            controlLatch = false;
                            break;
                        }
                    }
                    if (controlLatch) { // (b)
                        segmentType[i] = Mode.CONTROL;
                    }
                }
            }
        }

        // Steps 7 to 9 look at three segments at a time; if there are only two segments, add an empty
        // third segment of the same type as the second, so that we can apply the same optimizations
        if (segmentCount == 1) {
            segmentCount++;
            segmentType[2] = segmentType[1];
            segmentStart[2] = segmentStart[1] + segmentLength[1];
            segmentLength[2] = 0;
        }

        // Steps 7 to 9
        if (segmentCount >= 2) {
            for (i = 0; i < segmentCount - 1; i++) {
                Mode pm, tm, nm, lm;
                int tl, nl, ll, position;
                boolean lastSegment = false;

                pm = (i > 0 ? segmentType[i - 1] : Mode.NULL);

                tm = segmentType[i];
                tl = segmentLength[i];

                nm = segmentType[i + 1];
                nl = segmentLength[i + 1];

                lm = segmentType[i + 2];
                ll = segmentLength[i + 2];

                position = segmentStart[i];

                if (i + 2 == segmentCount) {
                    lastSegment = true;
                }

                Mode[] best = getBestModes(pm, tm, nm, lm, tl, nl, ll, position, lastSegment);
                segmentType[i] = (best[0] != Mode.CONTROL ? best[0] : segmentType[i - 1]);
                if (lastSegment) {
                    segmentType[i + 1] = (best[1] != Mode.CONTROL ? best[1] : segmentType[i]);
                    segmentType[i + 2] = (best[2] != Mode.CONTROL ? best[2] : segmentType[i + 1]);
                }
            }
        }

        // Copy segments back to modeMap
        for (i = 0; i <= segmentCount; i++) {
            for (int j = 0; j < segmentLength[i]; j++) {
                modeMap[segmentStart[i] + j] = segmentType[i];
            }
        }

        return modeMap;
    }

    /** Returns the modes which use the fewest bits for the current segment and the next two segments, per Annex D. */
    private Mode[] getBestModes(Mode pm, Mode tm, Mode nm, Mode lm, int tl, int nl, int ll, int position, boolean lastSegment) {
        Mode[] best = { tm, nm, lm };
        int bestBinaryLength = Integer.MAX_VALUE;
        for (Mode thisMode : getPossibleModes(tm)) {
            for (Mode nextMode : getPossibleModes(nm)) {
                for (Mode lastMode : getPossibleModes(lm)) {
                    int binaryLength = getBinaryLength(inputData, pm, thisMode, nextMode, lastMode, tl, nl, ll, position, lastSegment);
                    if (binaryLength <= bestBinaryLength) {
                        best[0] = thisMode;
                        best[1] = nextMode;
                        best[2] = lastMode;
                        bestBinaryLength = binaryLength;
                    }
                }
            }
        }
        return best;
    }

    /**
     * Returns the modes that a segment of the specified type can be encoded in, per Table D.1 in the spec. The order
     * matters: if there is a tie, the last mode wins. Per Annex D, the last mode is the segment's original type, and
     * the other modes are in order of type priority (Chinese, 8-bit binary, control, mixed, uppercase, lowercase, numeral).
     */
    private static Mode[] getPossibleModes(Mode type) {
        switch (type) {
            case CHINESE:
                return new Mode[] { Mode.BYTE, Mode.CHINESE };
            case NUMBER:
                return new Mode[] { Mode.CHINESE, Mode.BYTE, Mode.MIXED, Mode.NUMBER };
            case LOWER:
                return new Mode[] { Mode.CHINESE, Mode.BYTE, Mode.MIXED, Mode.LOWER };
            case UPPER:
                return new Mode[] { Mode.CHINESE, Mode.BYTE, Mode.MIXED, Mode.UPPER };
            case CONTROL:
                return new Mode[] { Mode.CHINESE, Mode.BYTE, Mode.CONTROL };
            case BYTE:
                return new Mode[] { Mode.CHINESE, Mode.BYTE };
            default:
                throw new OkapiInternalException("Unexpected segment type: " + type);
        }
    }

    private static int getBinaryLength(int[] inputData, Mode pm, Mode tm, Mode nm, Mode lm, int tl, int nl, int ll, int start, boolean lastSegment) {

        int binaryLength = getChunkLength(inputData, start, tl, pm, tm);          // prev -> this
        if (tm == Mode.CONTROL) tm = pm;                                          // control chars use shifts, so mode before applies after

        binaryLength += getChunkLength(inputData, (start + tl), nl, tm, nm);      // this -> next
        if (nm == Mode.CONTROL) nm = tm;                                          // control chars use shifts, so mode before applies after

        binaryLength += getChunkLength(inputData, (start + tl + nl), ll, nm, lm); // next -> last
        if (lm == Mode.CONTROL) lm = nm;                                          // control chars use shifts, so mode before applies after

        if (lastSegment) {
            switch (lm) {
                case CHINESE:
                    binaryLength += 13;
                    break;
                case NUMBER:
                    binaryLength += 10;
                    break;
                case LOWER:
                case UPPER:
                    binaryLength += 5;
                    break;
                case MIXED:
                    binaryLength += 10;
                    break;
                case BYTE:
                    binaryLength += 4;
                    break;
            }
        }

        return binaryLength;
    }

    private static int getChunkLength(int[] inputData, int start, int length, Mode lastMode, Mode thisMode) {

        // calculate cost of encoding
        int bits;
        switch (thisMode) {
            case CHINESE:
                bits = calcChineseLength(inputData, start, length);
                break;
            case NUMBER:
                bits = calcNumberLength(inputData, start, length);
                break;
            case LOWER:
                bits = 5 * length;
                break;
            case UPPER:
                bits = 5 * length;
                break;
            case MIXED:
                bits = calcMixedLength(inputData, start, length);
                break;
            case CONTROL:
                bits = 6 * length;
                break;
            case BYTE:
            default:
                bits = calcByteLength(inputData, start, length);
                break;
        }

        // calculate cost of switching
        switch (lastMode) {
            case NULL:
                bits += 4;
                break;
            case CHINESE:
                if (thisMode == Mode.CONTROL) {
                    bits += 100; // invalid encoding
                } else if (thisMode != Mode.CHINESE) {
                    bits += 13;
                }
                break;
            case NUMBER:
                if (thisMode == Mode.CONTROL) {
                    bits += 100; // invalid encoding
                } else if (thisMode != Mode.NUMBER) {
                    bits += 10;
                }
                break;
            case LOWER:
                switch (thisMode) {
                    case CHINESE:
                    case NUMBER:
                    case UPPER:
                        bits += 5;
                        break;
                    case MIXED:
                    case BYTE:
                        bits += 7;
                        break;
                    case CONTROL:
                        bits += 7 * length; // one shift per char
                        break;
                }
                break;
            case UPPER:
                switch (thisMode) {
                    case CHINESE:
                    case NUMBER:
                    case LOWER:
                        bits += 5;
                        break;
                    case MIXED:
                    case BYTE:
                        bits += 7;
                        break;
                    case CONTROL:
                        bits += 7 * length; // one shift per char
                        break;
                }
                break;
            case MIXED:
                if (thisMode == Mode.CONTROL) {
                    bits += 10 * length; // one shift per char
                } else if (thisMode != Mode.MIXED) {
                    bits += 10;
                }
                break;
            case BYTE:
                if (thisMode == Mode.CONTROL) {
                    bits += 100; // invalid encoding
                } else if (thisMode != Mode.BYTE) {
                    bits += 4;
                }
                break;
        }

        // add run length bits
        if (lastMode != Mode.BYTE && thisMode == Mode.BYTE) {
            bits += 9;
        }

        // add padding digit count bits
        if (lastMode != Mode.NUMBER && thisMode == Mode.NUMBER) {
            bits += 2;
        }

        return bits;
    }

    /** Calculates the bit length of encoding the specified section in Chinese mode (see Table 4 and Section 6.3.1). */
    private static int calcChineseLength(int[] inputData, int start, int length) {
        int bits = 0;
        for (int i = 0; i < length; i++) {
            bits += 13;
            if (i + 1 < length) {
                if (inputData[start + i] == '\r' &&
                    inputData[start + i + 1] == '\n') {
                    i++;
                }
                if (inputData[start + i] >= '0' &&
                    inputData[start + i] <= '9' &&
                    inputData[start + i + 1] >= '0' &&
                    inputData[start + i + 1] <= '9') {
                    i++;
                }
            }
        }
        return bits;
    }

    /** Calculates the bit length of encoding the specified section in number mode (see Table 4 and Section 6.3.2). */
    private static int calcNumberLength(int[] inputData, int start, int length) {
        int digits = 0;
        int others = 0;
        for (int i = start; i < start + length; i++) {
            if (inputData[i] >= '0' && inputData[i] <= '9') {
                digits++;
            } else if (inputData[i] != '\n') { // sequence "\r\n" counts once
                others++;
            }
        }
        int codes = ((digits + 2) / 3) + others;
        return 10 * codes;
    }

    /** Calculates the bit length of encoding the specified section in mixed mode (see Table 4, Table 9 and Section 6.3.5). */
    private static int calcMixedLength(int[] inputData, int start, int length) {
        int bits = 0;
        for (int i = 0; i < length; i++) {
            bits += 6;
            boolean ctrl = (Arrays.binarySearch(SHIFT_SET, inputData[start + i]) >= 0);
            if (ctrl) {
                bits += 10;
            }
        }
        return bits;
    }

    /** Calculates the bit length of encoding the specified section in byte mode (see Table 4 and Section 6.3.7). */
    private static int calcByteLength(int[] inputData, int start, int length) {
        int bits = 0;
        for (int i = 0; i < length; i++) {
            if (inputData[start + i] <= 0xFF) {
                bits += 8;
            } else {
                bits += 16;
            }
        }
        return bits;
    }

    /** Adds the length indicator for byte-encoded blocks. */
    private static void addByteCount(StringBuilder binary, int byte_count_posn, int byte_count) {
        for (int i = 0; i < 9; i++) {
            if (((byte_count - 1) & (0x100 >> i)) != 0) {
                binary.insert(byte_count_posn + i, '1');
            } else {
                binary.insert(byte_count_posn + i, '0');
            }
        }
    }

    /** Adds a control character to the data stream. */
    private void addShiftCharacter(StringBuilder binary, int shifty) {

        int glyph = positionOf(shifty, SHIFT_SET);

        info("SHT/");
        infoSpace(glyph);

        for (int i = 0x20; i > 0; i = i >> 1) {
            if ((glyph & i) != 0) {
                binary.append('1');
            } else {
                binary.append('0');
            }
        }
    }

    private void addErrorCorrection(StringBuilder binary, int data_posn, int layers, int ecc_level) {

        int block_size, data_size, ecc_size;
        int data_cw = GM_DATA_CODEWORDS[((layers - 1) * 5) + (ecc_level - 1)];
        int[] data = new int[data_cw];
        int[] block = new int[130];
        int[] data_block = new int[115];

        /* Convert from binary stream to 7-bit codewords */
        for (int i = 0; i < data_posn; i++) {
            for (int j = 0; j < 7; j++) {
                if (binary.charAt((i * 7) + j) == '1') {
                    data[i] += 0x40 >> j;
                }
            }
        }

        info("Codewords: ");
        for (int i = 0; i < data_posn; i++) {
            infoSpace(data[i]);
        }
        infoLine();

        /* Add padding codewords, if needed */
        if (data_posn < data_cw) {
            data[data_posn] = 0x00;
            for (int i = (data_posn + 1); i < data_cw; i++) {
                if ((i & 1) != 0) {
                    data[i] = 0x7e;
                } else {
                    data[i] = 0x00;
                }
            }
        }

        /* Get block sizes */
        int n1 = GM_N1[(layers - 1)];
        int b1 = GM_B1[(layers - 1)];
        int n2 = n1 - 1;
        int b2 = GM_B2[(layers - 1)];
        int e1 = GM_EBEB[((layers - 1) * 20) + ((ecc_level - 1) * 4)];
        int b3 = GM_EBEB[((layers - 1) * 20) + ((ecc_level - 1) * 4) + 1];
        int e2 = GM_EBEB[((layers - 1) * 20) + ((ecc_level - 1) * 4) + 2];

        /* Split the data into blocks */
        int wp = 0;
        for (int i = 0; i < (b1 + b2); i++) {
            if (i < b1) {
                block_size = n1;
            } else {
                block_size = n2;
            }
            if (i < b3) {
                ecc_size = e1;
            } else {
                ecc_size = e2;
            }
            data_size = block_size - ecc_size;

            for (int j = 0; j < data_size; j++) {
                data_block[j] = data[wp];
                wp++;
            }

            /* Calculate ECC data for this block */
            int[] ecc_block = new int[ecc_size];
            ReedSolomon rs = ReedSolomon.get(0x89, ecc_size, 1, true);
            int[] result = rs.encode(data_size, data_block);
            System.arraycopy(result, 0, ecc_block, 0, ecc_size);

            /* Correct error correction data but in reverse order */
            for (int j = 0; j < data_size; j++) {
                block[j] = data_block[j];
            }
            for (int j = 0; j < ecc_size; j++) {
                block[(j + data_size)] = ecc_block[ecc_size - j - 1];
            }

            for (int j = 0; j < n2; j++) {
                word[((b1 + b2) * j) + i] = block[j];
            }
            if (block_size == n1) {
                word[((b1 + b2) * (n1 - 1)) + i] = block[(n1 - 1)];
            }
        }
    }

    /** Places the codewords into their macromodules. */
    private void placeDataInGrid(int modules, int size) {
        int offset = 13 - ((modules - 1) / 2);
        for (int y = 0; y < modules; y++) {
            for (int x = 0; x < modules; x++) {
                int macromodule = GM_MACRO_MATRIX[((y + offset) * 27) + (x + offset)];
                placeMacroModule(x, y, word[macromodule * 2], word[(macromodule * 2) + 1], size);
            }
        }
    }

    /** Places the two specified 7-bit codewords into their macromodule. */
    private void placeMacroModule(int x, int y, int word1, int word2, int size) {
        int i = (x * 6) + 1;
        int j = (y * 6) + 1;
        grid[(j * size) + i + 2] = ((word2 & 0x40) != 0);
        grid[(j * size) + i + 3] = ((word2 & 0x20) != 0);
        grid[((j + 1) * size) + i] = ((word2 & 0x10) != 0);
        grid[((j + 1) * size) + i + 1] = ((word2 & 0x08) != 0);
        grid[((j + 1) * size) + i + 2] = ((word2 & 0x04) != 0);
        grid[((j + 1) * size) + i + 3] = ((word2 & 0x02) != 0);
        grid[((j + 2) * size) + i] = ((word2 & 0x01) != 0);
        grid[((j + 2) * size) + i + 1] = ((word1 & 0x40) != 0);
        grid[((j + 2) * size) + i + 2] = ((word1 & 0x20) != 0);
        grid[((j + 2) * size) + i + 3] = ((word1 & 0x10) != 0);
        grid[((j + 3) * size) + i] = ((word1 & 0x08) != 0);
        grid[((j + 3) * size) + i + 1] = ((word1 & 0x04) != 0);
        grid[((j + 3) * size) + i + 2] = ((word1 & 0x02) != 0);
        grid[((j + 3) * size) + i + 3] = ((word1 & 0x01) != 0);
    }

    /** Places the layer ID into each macromodule. */
    private void addLayerId(int size, int layers, int modules, int ecc_level) {

        int[] layerid = new int[layers + 1];
        int[] id = new int[modules * modules];

        /* Calculate Layer IDs */
        for (int i = 0; i <= layers; i++) {
            if (ecc_level == 1) {
                layerid[i] = 3 - (i % 4);
            } else {
                layerid[i] = (i + 5 - ecc_level) % 4;
            }
        }

        /* Calculate which value goes in each macromodule */
        int start = modules / 2;
        int stop = modules / 2;
        for (int layer = 0; layer <= layers; layer++) {
            for (int i = start; i <= stop; i++) {
                id[(start * modules) + i] = layerid[layer];
                id[(i * modules) + start] = layerid[layer];
                id[((modules - start - 1) * modules) + i] = layerid[layer];
                id[(i * modules) + (modules - start - 1)] = layerid[layer];
            }
            start--;
            stop++;
        }

        /* Place the data in the grid */
        for (int i = 0; i < modules; i++) {
            for (int j = 0; j < modules; j++) {
                grid[(((i * 6) + 1) * size) + (j * 6) + 1] = ((id[(i * modules) + j] & 0x02) != 0);
                grid[(((i * 6) + 1) * size) + (j * 6) + 2] = ((id[(i * modules) + j] & 0x01) != 0);
            }
        }
    }

    /** Encodes the specified string using GB2312, combining double-byte characters into 16-bit values. */
    private static int[] toGb2312Ints(String s) {
        try {
            Charset gb2312 = Charset.forName("GB2312");
            CharsetEncoder encoder = gb2312.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
            ByteBuffer buffer = encoder.encode(CharBuffer.wrap(s));
            byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            int doubles = 0;
            for (int i = 0; i < bytes.length; i++) {
                if ((bytes[i] & 0xFF) >>> 7 == 1) {
                    doubles++;
                }
            }
            int length = bytes.length - (doubles / 2);
            int[] data = new int[length];
            for (int i = 0, j = 0; i < bytes.length && j < data.length; i++, j++) {
                int b = (bytes[i] & 0xFF);
                if (b >>> 7 == 1) {
                    // combine two bytes into single 16-bit value
                    data[j] = (b << 8) + (bytes[i + 1] & 0xFF);
                    i++;
                } else {
                    // single byte character
                    data[j] = b;
                }
            }
            return data;
        } catch (UnsupportedCharsetException | CharacterCodingException e) {
            return null;
        }
    }
}
