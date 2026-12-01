/*
 * Copyright 2014 Robin Stuart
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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import uk.org.okapibarcode.graphics.Rectangle;

/**
 * <p>Implements Codablock F according to AIM Europe "Uniform Symbology Specification - Codablock F", 1995.
 *
 * <p>Codablock-F is a multi-row symbology using Code 128 encoding. It can encode any 8-bit ISO 8859-1 (Latin-1)
 * data up to approximately 1000 alpha-numeric characters or 2000 numeric digits in length.
 *
 * @author <a href="mailto:rstuart114@gmail.com">Robin Stuart</a>
 * @author Daniel Gredler
 */
public class CodablockF extends Symbol {

    private enum Mode {
        SHIFTA, LATCHA, SHIFTB, LATCHB, SHIFTC, LATCHC, AORB, ABORC, CANDB, CANDBB
    }

    private enum CfMode {
        MODEA, MODEB, MODEC
    }

    /* Annex A Table A.1 */
    private static final String[] C_128_TABLE = {
        "212222", "222122", "222221", "121223", "121322", "131222", "122213",
        "122312", "132212", "221213", "221312", "231212", "112232", "122132", "122231", "113222",
        "123122", "123221", "223211", "221132", "221231", "213212", "223112", "312131", "311222",
        "321122", "321221", "312212", "322112", "322211", "212123", "212321", "232121", "111323",
        "131123", "131321", "112313", "132113", "132311", "211313", "231113", "231311", "112133",
        "112331", "132131", "113123", "113321", "133121", "313121", "211331", "231131", "213113",
        "213311", "213131", "311123", "311321", "331121", "312113", "312311", "332111", "314111",
        "221411", "431111", "111224", "111422", "121124", "121421", "141122", "141221", "112214",
        "112412", "122114", "122411", "142112", "142211", "241211", "221114", "413111", "241112",
        "134111", "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112",
        "421211", "212141", "214121", "412121", "111143", "111341", "131141", "114113", "114311",
        "411113", "411311", "113141", "114131", "311141", "411131", "211412", "211214", "211232",
        "2331112"};

    private Integer columns;

    /**
     * Creates a new instance.
     */
    public CodablockF() {
        this.humanReadableLocation = HumanReadableLocation.NONE;
        this.defaultHeight = 15;
    }

    /**
     * Sets the width of the symbol by specifying the number of columns of data codewords,
     * excluding start character, stop character, character subset selector, row indicator
     * and row check character. Valid values are 4-62.
     *
     * @param columns the number of data columns in this symbol
     */
    public void setDataColumns(int columns) {
        if (columns < 4 || columns > 62) {
            throw new IllegalArgumentException("Data column count must be between 4 and 62");
        }
        this.columns = columns;
    }

    /**
     * Returns the number of data columns used by this symbol, or {@code null} if the number
     * of data columns has not been set.
     *
     * @return the number of data columns in this symbol
     */
    public Integer getDataColumns() {
        return columns;
    }

    /**
     * Codablock F is not currently listed in the GS1 specification as a GS1-supporting symbology. However,
     * it did support EAN/UCC application identifiers before EAN and UCC became GS1, so it did historically
     * support what eventually became the GS1 data format.
     */
    @Override
    public boolean supportsGs1() {
        return true;
    }

    @Override
    protected void encode() {

        int input_length;
        int min_module_height;
        int[] row_indicator = new int[44];
        int[] row_check = new int[44];

        inputData = toBytes(content, StandardCharsets.ISO_8859_1, 0x00);
        if (inputData == null) {
            throw OkapiInputException.invalidCharactersInInput();
        }

        input_length = inputData.length - 1;
        if (input_length > 5450) {
            throw OkapiInputException.inputTooLong();
        }

        /* Determine the number of columns to use */
        int cols;
        if (columns != null) {
            /* Use the column count provided by the user */
            cols = columns;
        } else {
            /* Guess how many characters will be needed to encode the data */
            double estimate = 2.0; // two for check digits
            Mode lastMode = Mode.AORB; // Codablock always starts with Code A
            for (int i = 0; i < input_length; i++) {
                Mode currentMode = findSubset(inputData[i]);
                if (currentMode != lastMode) {
                    estimate += 1.0;
                }
                if (currentMode != Mode.ABORC) {
                    estimate += 1.0;
                } else {
                    estimate += 0.5;
                }
                if (inputData[i] > 127) {
                    estimate += 1.0;
                }
                lastMode = currentMode;
            }
            /* Guess symbol size based on the above codeword count guess */
            int rows = (int) (0.5 + Math.sqrt(estimate / 1.45));
            rows = Math.min(Math.max(rows, 2), 44);
            cols = (int) estimate / rows;
            cols = Math.min(Math.max(cols, 4), 62);
        }

        /* Encode the data */
        CfMode[] subsets = new CfMode[44];
        byte[][] blockMatrix = new byte[44][62];
        boolean gs1 = (inputDataType == DataType.GS1);
        boolean adjustable = (columns == null); // not specified by user
        FinalState state = data_encode_blockf(inputData, cols, gs1, readerInit, blockMatrix, subsets);
        while (adjustable && state == null && cols < 62) {
            cols++;
            state = data_encode_blockf(inputData, cols, gs1, readerInit, blockMatrix, subsets);
        }
        if (state == null) {
            throw OkapiInputException.inputTooLong();
        }
        CfMode finalMode = state.mode;
        int rows = state.rows;

        /* Add check digits - Annex F */
        /* Skips leading FNC1, per Section 4.5.8 */
        int k1 = 0;
        int k2 = 0;
        int start = (input_length > 0 && inputData[0] == FNC1) ? 1 : 0;
        for (int i = start; i < input_length; i++) {
            int val = (inputData[i] != FNC1 ? inputData[i] : 29 /* GS */);
            k1 += (i - start + 1) * val;
            k2 += (i - start) * val;
        }
        k1 = k1 % 86;
        k2 = k2 % 86;
        byte bk1 = toSymbolValue(k1, finalMode);
        byte bk2 = toSymbolValue(k2, finalMode);
        blockMatrix[rows - 1][cols - 2] = bk1;
        blockMatrix[rows - 1][cols - 1] = bk2;

        /* Calculate row height (4.6.1.a) */
        min_module_height = (int) (0.55 * cols) + 3;
        if (min_module_height < 8) {
            min_module_height = 8;
        }

        /* Encode the Row Indicator in the First Row of the Symbol - Table D2 (see Table F1 notes) */
        row_indicator[0] = toSymbolValue(rows - 2, subsets[0]);

        /* Encode the Row Indicator in the Second and Subsequent Rows of the Symbol - Table D3 (see Table F1 notes) */
        for (int i = 1; i < rows; i++) {
            /* Note that the second row is row number 1 because counting starts from 0 */
            row_indicator[i] = toSymbolValue(i + 42, subsets[i]);
        }

        /* Calculate row check digits - Annex E */
        for (int i = 0; i < rows; i++) {
            int k = 103;
            switch (subsets[i]) {
                case MODEA:
                    k += 98;
                    break;
                case MODEB:
                    k += 100;
                    break;
                case MODEC:
                    k += 99;
                    break;
            }
            k += 2 * row_indicator[i];
            for (int j = 0; j < cols; j++) {
                k += (j + 3) * blockMatrix[i][j];
            }
            row_check[i] = k % 103;
        }

        readable = "";
        rowCount = rows;
        pattern = new String[rowCount];
        rowHeight = new int[rowCount];

        infoLine("Grid Size: " + cols + " X " + rows);
        infoLine("K1 Check Digit: ", bk1);
        infoLine("K2 Check Digit: ", bk2);

        /* Resolve the data into patterns and place in symbol structure */
        info("Encoding: ");
        int expectedRowPatternLen = (cols + 5) * 6 + 1;
        StringBuilder row = new StringBuilder(expectedRowPatternLen);
        for (int i = 0; i < rows; i++) {

            row.setLength(0);

            /* Start character */
            row.append(C_128_TABLE[103]); /* Always Start A */

            switch (subsets[i]) {
                case MODEA:
                    row.append(C_128_TABLE[98]);
                    info("MODEA ");
                    break;
                case MODEB:
                    row.append(C_128_TABLE[100]);
                    info("MODEB ");
                    break;
                case MODEC:
                    row.append(C_128_TABLE[99]);
                    info("MODEC ");
                    break;
            }

            row.append(C_128_TABLE[row_indicator[i]]);
            infoSpace(row_indicator[i]);

            for (int j = 0; j < cols; j++) {
                row.append(C_128_TABLE[blockMatrix[i][j]]);
                infoSpace(blockMatrix[i][j]);
            }

            row.append(C_128_TABLE[row_check[i]]);
            info('(');
            info(row_check[i]);
            info(") ");

            /* Stop character */
            row.append(C_128_TABLE[106]);
            assert row.length() == expectedRowPatternLen;

            /* Write the information into the symbol */
            pattern[i] = row.toString();
            rowHeight[i] = defaultHeight;
        }
        infoLine();
    }

    private static Mode findSubset(int letter) {
        Mode mode;
        if (letter == FNC1) {
            mode = Mode.AORB;
        } else if (letter <= 31) {
            mode = Mode.SHIFTA;
        } else if (letter >= 48 && letter <= 57) {
            mode = Mode.ABORC;
        } else if (letter <= 95) {
            mode = Mode.AORB;
        } else if (letter <= 127) {
            mode = Mode.SHIFTB;
        } else if (letter <= 159) {
            mode = Mode.SHIFTA;
        } else if (letter <= 223) {
            mode = Mode.AORB;
        } else {
            mode = Mode.SHIFTB;
        }
        return mode;
    }

    /** Converts a data check character value to a symbol character value, per Table F1. */
    private static byte toSymbolValue(int k, CfMode mode) {
        if (mode == CfMode.MODEC) {
            return (byte) k;
        }
        if (k < 32) {
            return (byte) (k + 64);
        }
        if (k < 48) {
            return (byte) (k - 32);
        }
        return (byte) (k - 22);
    }

    private static FinalState data_encode_blockf(int[] inputData, int cols, boolean gs1, boolean readerInit,
                                                 byte[][] blockMatrix, CfMode[] subsets) {

        int i, j, input_position, current_row;
        int column_position, c;
        CfMode current_mode;
        boolean done = false; // done with the current character?
        boolean exit = false; // finished processing all characters?
        int input_length = inputData.length - 1;

        current_row = 0;
        current_mode = CfMode.MODEA;
        column_position = 0;
        input_position = 0;
        c = 0;

        do {
            done = (input_position >= input_length);
            /* 'done' ensures that the instructions are followed in the correct order for each input character */

            if (column_position == 0) {
                /* The Beginning of a row */
                c = cols;
                current_mode = character_subset_select(inputData, input_position);
                subsets[current_row] = current_mode;
                if (current_row == 0 && gs1) {
                    /* Section 4.4.7.1 */
                    blockMatrix[current_row][column_position] = 102; /* FNC1 */
                    column_position++;
                    c--;
                }
                if (current_row == 0 && readerInit) {
                    /* Section 4.4.7.3 */
                    blockMatrix[current_row][column_position] = 96; /* FNC3 */
                    column_position++;
                    c--;
                    if (subsets[current_row] == CfMode.MODEC) {
                        current_mode = CfMode.MODEB;
                        subsets[current_row] = current_mode;
                    }
                }
            }

            if (!done) {
                if (inputData[input_position] == FNC1) {
                    blockMatrix[current_row][column_position] = 102; /* FNC1 */
                    column_position++;
                    c--;
                    input_position++;
                    done = true;
                }
            }

            if (!done) {
                if (c <= 2) {
                    /* Annex B section 1 rule 1 */
                    /* Ensure that there is sufficient encodation capacity to continue (using the rules of Annex B.2). */
                    switch (current_mode) {
                        case MODEA: /* Table B1 applies */
                            if (findSubset(inputData[input_position]) == Mode.ABORC) {
                                blockMatrix[current_row][column_position] = a3_convert(inputData[input_position]);
                                column_position++;
                                c--;
                                input_position++;
                                done = true;
                            }
                            else if ((findSubset(inputData[input_position]) == Mode.SHIFTB) && (c == 1)) {
                                /* Needs two symbols */
                                blockMatrix[current_row][column_position] = 100; /* Code B */
                                column_position++;
                                c--;
                                done = true;
                            }
                            else if (inputData[input_position] >= 224) {
                                /* Needs three symbols */
                                blockMatrix[current_row][column_position] = 100; /* Code B */
                                column_position++;
                                c--;
                                if (c == 1) {
                                    blockMatrix[current_row][column_position] = 101; /* Code A */
                                    column_position++;
                                    c--;
                                }
                                done = true;
                            }
                            else if (inputData[input_position] >= 128 && c == 1) {
                                /* Needs two symbols */
                                blockMatrix[current_row][column_position] = 100; /* Code B */
                                column_position++;
                                c--;
                                done = true;
                            }
                            break;
                        case MODEB: /* Table B2 applies */
                            if (findSubset(inputData[input_position]) == Mode.ABORC) {
                                blockMatrix[current_row][column_position] = a3_convert(inputData[input_position]);
                                column_position++;
                                c--;
                                input_position++;
                                done = true;
                            }
                            else if ((findSubset(inputData[input_position]) == Mode.SHIFTA) && (c == 1)) {
                                /* Needs two symbols */
                                blockMatrix[current_row][column_position] = 101; /* Code A */
                                column_position++;
                                c--;
                                done = true;
                            }
                            else if (inputData[input_position] >= 128 && inputData[input_position] <= 159) {
                                /* Needs three symbols */
                                blockMatrix[current_row][column_position] = 101; /* Code A */
                                column_position++;
                                c--;
                                if (c == 1) {
                                    blockMatrix[current_row][column_position] = 100; /* Code B */
                                    column_position++;
                                    c--;
                                }
                                done = true;
                            }
                            else if (inputData[input_position] >= 160 && c == 1) {
                                /* Needs two symbols */
                                blockMatrix[current_row][column_position] = 101; /* Code A */
                                column_position++;
                                c--;
                                done = true;
                            }
                            break;
                        case MODEC: /* Table B3 applies */
                            if ((findSubset(inputData[input_position]) != Mode.ABORC) && (c == 1)) {
                                /* Needs two symbols */
                                blockMatrix[current_row][column_position] = 101; /* Code A */
                                column_position++;
                                c--;
                                done = true;
                            }
                            else if (((findSubset(inputData[input_position]) == Mode.ABORC)
                                    && (findSubset(inputData[input_position + 1]) != Mode.ABORC))
                                    && (c == 1)) {
                                /* Needs two symbols */
                                blockMatrix[current_row][column_position] = 101; /* Code A */
                                column_position++;
                                c--;
                                done = true;
                            }
                            else if (inputData[input_position] >= 128) {
                                /* Needs three symbols */
                                blockMatrix[current_row][column_position] = 101; /* Code A */
                                column_position++;
                                c--;
                                if (c == 1) {
                                    blockMatrix[current_row][column_position] = 100; /* Code B */
                                    column_position++;
                                    c--;
                                }
                                done = true;
                            }
                            break;
                    }
                }
            }

            if (!done) {
                if (((findSubset(inputData[input_position]) == Mode.AORB)
                        || (findSubset(inputData[input_position]) == Mode.SHIFTA))
                        && (current_mode == CfMode.MODEA)) {
                    /* Annex B section 1 rule 2 */
                    /* If in Code Subset A and the next data character can be encoded in Subset A encode the next
                     character. */
                    if (inputData[input_position] >= 128) {
                        /* Extended ASCII character */
                        blockMatrix[current_row][column_position] = 101; /* FNC4 */
                        column_position++;
                        c--;
                    }
                    blockMatrix[current_row][column_position] = a3_convert(inputData[input_position]);
                    column_position++;
                    c--;
                    input_position++;
                    done = true;
                }
            }

            if (!done) {
                if (((findSubset(inputData[input_position]) == Mode.AORB)
                        || (findSubset(inputData[input_position]) == Mode.SHIFTB))
                        && (current_mode == CfMode.MODEB)) {
                    /* Annex B section 1 rule 3 */
                    /* If in Code Subset B and the next data character can be encoded in subset B, encode the next
                     character. */
                    if (inputData[input_position] >= 128) {
                        /* Extended ASCII character */
                        blockMatrix[current_row][column_position] = 100; /* FNC4 */
                        column_position++;
                        c--;
                    }
                    blockMatrix[current_row][column_position] = a3_convert(inputData[input_position]);
                    column_position++;
                    c--;
                    input_position++;
                    done = true;
                }
            }

            if (!done) {
                if (((findSubset(inputData[input_position]) == Mode.ABORC)
                        && (findSubset(inputData[input_position + 1]) == Mode.ABORC))
                        && (current_mode == CfMode.MODEC)) {
                    /* Annex B section 1 rule 4 */
                    /* If in Code Subset C and the next data are 2 digits, encode them. */
                    blockMatrix[current_row][column_position] = (byte)
                            (((inputData[input_position] - '0') * 10) +
                            (inputData[input_position + 1] - '0'));
                    column_position++;
                    c--;
                    input_position += 2;
                    done = true;
                }
            }

            if (!done) {
                if (((current_mode == CfMode.MODEA) || (current_mode == CfMode.MODEB))
                        && ((findSubset(inputData[input_position]) == Mode.ABORC)
                        || (inputData[input_position] == FNC1))) {
                    // Count the number of numeric digits
                    // If 4 or more numeric data characters occur together when in subsets A or B:
                    //   a. If there is an even number of numeric data characters, insert a Code C character before the
                    //      first numeric digit to change to subset C.
                    //   b. If there is an odd number of numeric data characters, insert a Code Set C character immediately
                    //      after the first numeric digit to change to subset C.
                    i = 0;
                    j = 0;
                    do {
                        i++;
                        if (inputData[input_position + j] == FNC1) {
                            i++;
                        }
                        j++;
                    } while ((findSubset(inputData[input_position + j]) == Mode.ABORC)
                            || ((inputData[input_position + j] == FNC1) && i % 2 == 0));
                    i--;

                    if (i >= 4) {
                        /* Annex B section 1 rule 5 */
                        if (i % 2 == 1) {
                            /* Annex B section 1 rule 5a */
                            blockMatrix[current_row][column_position] = 99; /* Code C */
                            column_position++;
                            c--;
                            blockMatrix[current_row][column_position] = (byte)
                                (((inputData[input_position] - '0') * 10) +
                                (inputData[input_position + 1] - '0'));
                            column_position++;
                            c--;
                            input_position += 2;
                            current_mode = CfMode.MODEC;
                        } else {
                            /* Annex B section 1 rule 5b */
                            blockMatrix[current_row][column_position] = a3_convert(inputData[input_position]);
                            column_position++;
                            c--;
                            input_position++;
                        }
                        done = true;
                    } else {
                        blockMatrix[current_row][column_position] = a3_convert(inputData[input_position]);
                        column_position++;
                        c--;
                        input_position++;
                        done = true;
                    }
                }
            }

            if (!done) {
                if ((current_mode == CfMode.MODEB) && (findSubset(inputData[input_position]) == Mode.SHIFTA)) {
                    /* Annex B section 1 rule 6 */
                    /*  When in subset B and an ASCII control character occurs in the data:
                     a.   If there is a lower case character immediately following the control character, insert a Shift
                     character before the control character.
                     b.   Otherwise, insert a Code A character before the control character to change to subset A. */
                    if ((inputData[input_position + 1] >= 96) && (inputData[input_position + 1] <= 127)) {
                        /* Annex B section 1 rule 6a */
                        if (inputData[input_position] >= 128) {
                            /* Extended ASCII character */
                            blockMatrix[current_row][column_position] = 100; /* FNC4 */
                            column_position++;
                            c--;
                        }
                        blockMatrix[current_row][column_position] = 98; /* Shift */
                        column_position++;
                        c--;
                        blockMatrix[current_row][column_position] = a3_convert(inputData[input_position]);
                        column_position++;
                        c--;
                        input_position++;
                    } else {
                        /* Annex B section 1 rule 6b */
                        blockMatrix[current_row][column_position] = 101; /* Code A */
                        column_position++;
                        c--;
                        if (inputData[input_position] >= 128) {
                            /* Extended ASCII character */
                            blockMatrix[current_row][column_position] = 101; /* FNC4 */
                            column_position++;
                            c--;
                        }
                        blockMatrix[current_row][column_position] = a3_convert(inputData[input_position]);
                        column_position++;
                        c--;
                        input_position++;
                        current_mode = CfMode.MODEA;
                    }
                    done = true;
                }
            }

            if (!done) {
                if ((current_mode == CfMode.MODEA) && (findSubset(inputData[input_position]) == Mode.SHIFTB)) {
                    /* Annex B section 1 rule 7 */
                    /* When in subset A and a lower case character occurs in the data:
                     a.   If following that character, a control character occurs in the data before the occurrence of
                     another lower case character, insert a Shift character before the lower case character.
                     b.   Otherwise, insert a Code B character before the lower case character to change to subset B. */
                    if (input_position + 2 < inputData.length
                            && (findSubset(inputData[input_position + 1]) == Mode.SHIFTA)
                            && (findSubset(inputData[input_position + 2]) == Mode.SHIFTB)) {
                        /* Annex B section 1 rule 7a */
                        if (inputData[input_position] >= 128) {
                            /* Extended ASCII character */
                            blockMatrix[current_row][column_position] = 101; /* FNC4 */
                            column_position++;
                            c--;
                        }
                        blockMatrix[current_row][column_position] = 98; /* Shift */
                        column_position++;
                        c--;
                        blockMatrix[current_row][column_position] = a3_convert(inputData[input_position]);
                        column_position++;
                        c--;
                        input_position++;
                    } else {
                        /* Annex B section 1 rule 7b */
                        blockMatrix[current_row][column_position] = 100; /* Code B */
                        column_position++;
                        c--;
                        if (inputData[input_position] >= 128) {
                            /* Extended ASCII character */
                            blockMatrix[current_row][column_position] = 100; /* FNC4 */
                            column_position++;
                            c--;
                        }
                        blockMatrix[current_row][column_position] = a3_convert(inputData[input_position]);
                        column_position++;
                        c--;
                        input_position++;
                        current_mode = CfMode.MODEB;
                    }
                    done = true;
                }
            }

            if (!done) {
                if ((current_mode == CfMode.MODEC) && ((findSubset(inputData[input_position]) != Mode.ABORC)
                        || (findSubset(inputData[input_position + 1]) != Mode.ABORC))) {
                    /* Annex B section 1 rule 8 */
                    /*  When in subset C and a non-numeric character (or a single digit) occurs in the data, insert a Code
                     A or Code B character before that character, following rules 8a and 8b to determine between code
                     subsets A and B.
                     a.    If an ASCII control character (eg NUL) occurs in the data before any lower case character, use
                     Code A.
                     b.    Otherwise use Code B. */
                    if (findSubset(inputData[input_position]) == Mode.SHIFTA) {
                        /* Annex B section 1 rule 8a */
                        blockMatrix[current_row][column_position] = 101; /* Code A */
                        column_position++;
                        c--;
                        if (inputData[input_position] >= 128) {
                            /* Extended ASCII character */
                            blockMatrix[current_row][column_position] = 101; /* FNC4 */
                            column_position++;
                            c--;
                        }
                        blockMatrix[current_row][column_position] = a3_convert(inputData[input_position]);
                        column_position++;
                        c--;
                        input_position++;
                        current_mode = CfMode.MODEA;
                    } else {
                        /* Annex B section 1 rule 8b */
                        blockMatrix[current_row][column_position] = 100; /* Code B */
                        column_position++;
                        c--;
                        if (inputData[input_position] >= 128) {
                            /* Extended ASCII character */
                            blockMatrix[current_row][column_position] = 100; /* FNC4 */
                            column_position++;
                            c--;
                        }
                        blockMatrix[current_row][column_position] = a3_convert(inputData[input_position]);
                        column_position++;
                        c--;
                        input_position++;
                        current_mode = CfMode.MODEB;
                    }
                    done = true;
                }
            }

            if (input_position == input_length) {
                /* End of data - Annex B rule 5a */
                if (c == 1) {
                    if (current_mode == CfMode.MODEA) {
                        blockMatrix[current_row][column_position] = 100; /* Code B */
                        current_mode = CfMode.MODEB;
                    } else {
                        blockMatrix[current_row][column_position] = 101; /* Code A */
                        current_mode = CfMode.MODEA;
                    }
                    column_position++;
                    c--;
                }

                if (c == 0) {
                    /* Another row is needed */
                    if (current_row == 43) {
                        /* No room, already at maximum 44 rows */
                        return null;
                    }
                    column_position = 0;
                    c = cols;
                    current_row++;
                    subsets[current_row] = CfMode.MODEA;
                    current_mode = CfMode.MODEA;
                }

                if (c > 2) {
                    /* Fill up the last row */
                    do {
                        if (current_mode == CfMode.MODEA) {
                            blockMatrix[current_row][column_position] = 100; /* Code B */
                            current_mode = CfMode.MODEB;
                        } else {
                            blockMatrix[current_row][column_position] = 101; /* Code A */
                            current_mode = CfMode.MODEA;
                        }
                        column_position++;
                        c--;
                    } while (c > 2);
                }

                /* If (c == 2) { do nothing } */

                exit = true;

            } else {
                if (c <= 0) {
                    /* Start new row - Annex B rule 5b */
                    column_position = 0;
                    current_row++;
                    if (current_row > 43) {
                        /* too many rows, data does not fit in specified number of columns */
                        return null;
                    }
                }
            }

        } while (!exit);

        if (current_row == 0) {
            /* fill up the first row */
            for(c = column_position; c < cols; c++) {
                if(current_mode == CfMode.MODEA) {
                    blockMatrix[current_row][c] = 100; /* Code B */
                    current_mode = CfMode.MODEB;
                } else {
                    blockMatrix[current_row][c] = 101; /* Code A */
                    current_mode = CfMode.MODEA;
                }
            }
            current_row++;
            /* add a second row */
            subsets[current_row] = CfMode.MODEA;
            current_mode = CfMode.MODEA;
            for(c = 0; c < cols - 2; c++) {
                if(current_mode == CfMode.MODEA) {
                    blockMatrix[current_row][c] = 100; /* Code B */
                    current_mode = CfMode.MODEB;
                } else {
                    blockMatrix[current_row][c] = 101; /* Code A */
                    current_mode = CfMode.MODEA;
                }
            }
        }

        return new FinalState(current_mode, current_row + 1);
    }

    private static CfMode character_subset_select(int[] inputData, int pos) {

        /* Section 4.5.2 - Determining the Character Subset Selector in a Row */

        if (inputData[pos] >= '0' &&
            inputData[pos] <= '9'&&
            pos + 1 < inputData.length &&
            inputData[pos + 1] >= '0' &&
            inputData[pos + 1] <= '9') {
            /* Rule 1 */
            return CfMode.MODEC;
        }

        if (inputData[pos] >= 128 && inputData[pos] <= 160) {
            /* Rule 2 (i) */
            return CfMode.MODEA;
        }

        if (inputData[pos] >= 0 && inputData[pos] <= 31) {
            /* Rule 3 */
            return CfMode.MODEA;
        }

        /* Rule 4 */
        return CfMode.MODEB;
    }

    private static byte a3_convert(int source) {
        /* Annex A section 3 */
        if (source < 32) {
            return (byte) (source + 64);
        } else if (source <= 127) {
            return (byte) (source - 32);
        } else if (source <= 159) {
            return (byte) ((source - 128) + 64);
        } else { // source >= 160
            return (byte) ((source - 128) - 32);
        }
    }

    @Override
    protected void plotSymbol() {

        List< Rectangle > dividers = new ArrayList<>();
        int x, y, w, h;
        boolean black;

        resetPlotElements();

        y = 1;
        h = 1;
        for (int yBlock = 0; yBlock < rowCount; yBlock++) {
            black = true;
            x = 0;
            h = rowHeight[yBlock];
            String p = pattern[yBlock];
            for (int xBlock = 0; xBlock < p.length(); xBlock++) {
                char c = p.charAt(xBlock);
                w = (c - '0') * moduleWidth;
                if (black) {
                    if (w != 0 && h != 0) {
                        addRectangle(x, y, w, h);
                    }
                    if ((x + w) > symbolWidth) {
                        symbolWidth = x + w;
                    }
                }
                black = !black;
                x += w;
            }
            y += h;
            if (y > symbolHeight) {
                symbolHeight = y;
            }
            if (yBlock != (rowCount - 1)) {
                dividers.add(new Rectangle(11 * moduleWidth, y - 1, symbolWidth - (24 * moduleWidth), 2));
            }
        }

        /* Add bars between rows last, so they do not interfere with rectangle merging */
        for (Rectangle divider : dividers) {
            addRectangle(divider);
        }

        /* Add top and bottom binding bars */
        addRectangle(0, 0, symbolWidth, 2); // top
        addRectangle(0, y - 1, symbolWidth, 2); // bottom
        symbolHeight = y + 1;
    }

    private static final class FinalState {
        public final CfMode mode;
        public final int rows;
        public FinalState(CfMode mode, int rows) {
            this.mode = mode;
            this.rows = rows;
        }
    }
}
