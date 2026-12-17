/*
 * Copyright 2014-2018 Robin Stuart, Daniel Gredler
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

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static uk.org.okapibarcode.backend.HumanReadableLocation.BOTTOM;
import static uk.org.okapibarcode.backend.HumanReadableLocation.NONE;
import static uk.org.okapibarcode.backend.HumanReadableLocation.TOP;
import static uk.org.okapibarcode.graphics.TextAlignment.CENTER;
import static uk.org.okapibarcode.util.Arrays.containsAt;
import static uk.org.okapibarcode.util.Arrays.positionOf;
import static uk.org.okapibarcode.util.Doubles.roughlyEqual;

import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import uk.org.okapibarcode.graphics.Circle;
import uk.org.okapibarcode.graphics.Hexagon;
import uk.org.okapibarcode.graphics.Rectangle;
import uk.org.okapibarcode.graphics.TextAlignment;
import uk.org.okapibarcode.graphics.TextBox;
import uk.org.okapibarcode.output.Java2DRenderer;
import uk.org.okapibarcode.util.EciMode;
import uk.org.okapibarcode.util.Gs1;

/**
 * Generic barcode symbology base class.
 *
 * @author <a href="mailto:rstuart114@gmail.com">Robin Stuart</a>
 */
public abstract class Symbol {

    // TODO: GS1 data is encoded slightly differently depending on whether [AI]data content
    // is used, or if FNC1 escape sequences are used. We may want to make sure that they
    // encode to the same output.

    /** The type of input data to expect in {@link #setContent(String)}. */
    public enum DataType {
        /** Extended Channel Interpretations (the default). */
        ECI,
        /** GS1 Application Identifier and data pairs in "[AI]DATA" format. */
        GS1,
        /** Health Industry Bar Code number (without check digit). */
        HIBC
    }

    protected static final int FNC1 = -1;
    protected static final int FNC2 = -2;
    protected static final int FNC3 = -3;
    protected static final int FNC4 = -4;

    protected static final String FNC1_STRING = "\\<FNC1>";
    protected static final String FNC2_STRING = "\\<FNC2>";
    protected static final String FNC3_STRING = "\\<FNC3>";
    protected static final String FNC4_STRING = "\\<FNC4>";

    private static char[] HIBC_CHAR_TABLE = {
        '0', '1', '2', '3', '4', '5', '6', '7', '8', '9',
        'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H', 'I', 'J',
        'K', 'L', 'M', 'N', 'O', 'P', 'Q', 'R', 'S', 'T',
        'U', 'V', 'W', 'X', 'Y', 'Z', '-', '.', ' ', '$',
        '/', '+', '%' };

    // user-specified values and settings

    protected DataType inputDataType = DataType.ECI;
    protected int eciModeRequested = -1;
    protected boolean readerInit;
    protected int defaultHeight = 40;
    protected int quietZoneHorizontal = 0;
    protected int quietZoneVertical = 0;
    protected int moduleWidth = 1;
    protected Font font;
    protected String fontName = "Helvetica";
    protected int fontSize = 8;
    protected HumanReadableLocation humanReadableLocation = BOTTOM;
    protected TextAlignment humanReadableAlignment = CENTER;
    protected boolean emptyContentAllowed = false;

    // internal state calculated during encoding

    protected String content;
    protected int eciMode = -1;
    protected int[] inputData; // usually bytes (values 0-255), but may also contain FNC flags
    protected String readable = "";
    protected String[] pattern;
    protected int[] rowHeight;
    protected int rowCount;
    protected int symbolHeight;
    protected int symbolWidth;
    protected StringBuilder encodeInfo = new StringBuilder();
    protected ArrayList< TextBox > texts = new ArrayList<>();        // note positions do not account for quiet zones (handled in renderers)
    protected ArrayList< Hexagon > hexagons = new ArrayList<>();     // note positions do not account for quiet zones (handled in renderers)
    protected ArrayList< Circle > target = new ArrayList<>();        // note positions do not account for quiet zones (handled in renderers)
    protected ArrayList< Rectangle > rectangles = new ArrayList<>(); // note positions do not account for quiet zones (handled in renderers)
    protected Map< Double, Rectangle > prevRectangles = new HashMap<>(); // x-position -> last seen rectangle at that position (optimization)

    /**
     * <p>Sets the type of input data. This setting influences what pre-processing is done on
     * data before encoding in the symbol. For example: for {@code GS1} mode the AI data will
     * be used to calculate the position of 'FNC1' characters.
     *
     * <p>Valid values are:
     *
     * <ul>
     * <li>{@code ECI}: Extended Channel Interpretations (default)
     * <li>{@code GS1}: Application Identifier and data pairs in "[AI]DATA" format
     * <li>{@code HIBC}: Health Industry Bar Code number (without check digit)
     * </ul>
     *
     * @param dataType the type of input data
     */
    public void setDataType(DataType dataType) {
        if (dataType == DataType.GS1 && !supportsGs1()) {
            throw new IllegalArgumentException("This symbology type does not support GS1 data");
        }
        inputDataType = dataType;
    }

    /**
     * Returns the type of input data in this symbol.
     *
     * @return the type of input data in this symbol
     */
    public DataType getDataType() {
        return inputDataType;
    }

    /**
     * Returns {@code true} if this type of symbology supports GS1 data.
     *
     * @return {@code true} if this type of symbology supports GS1 data
     */
    public boolean supportsGs1() {
        return false;
    }

    /**
     * If set to {@code true}, the symbol is prefixed with a "Reader Initialization"
     * or "Reader Programming" instruction.
     *
     * @param readerInit whether or not to enable reader initialization
     */
    public void setReaderInit(boolean readerInit) {
        this.readerInit = readerInit;
    }

    /**
     * Returns whether or not reader initialization is enabled.
     *
     * @return whether or not reader initialization is enabled
     */
    public boolean getReaderInit() {
        return readerInit;
    }

    /**
     * Sets the default bar height for this symbol.
     * The default value is {@code 40}.
     *
     * @param barHeight the default bar height for this symbol
     */
    public void setBarHeight(int barHeight) {
        this.defaultHeight = barHeight;
    }

    /**
     * Returns the default bar height for this symbol.
     * The default value is {@code 40}.
     *
     * @return the default bar height for this symbol
     */
    public int getBarHeight() {
        return defaultHeight;
    }

    /**
     * Sets the module width for this symbol.
     * The default value is {@code 1}.
     *
     * @param moduleWidth the module width for this symbol
     */
    public void setModuleWidth(int moduleWidth) {
        if (moduleWidth < 1) {
            throw new IllegalArgumentException("Invalid module width: " + moduleWidth);
        }
        this.moduleWidth = moduleWidth;
    }

    /**
     * Returns the module width for this symbol.
     * The default value is {@code 1}.
     *
     * @return the module width for this symbol
     */
    public int getModuleWidth() {
        return moduleWidth;
    }

    /**
     * Sets the horizontal quiet zone (white space) added to the left and to the right of this symbol.
     * The default value is {@code 0}.
     *
     * @param quietZoneHorizontal the horizontal quiet zone (white space) added to the left and to the right of this symbol
     */
    public void setQuietZoneHorizontal(int quietZoneHorizontal) {
        this.quietZoneHorizontal = quietZoneHorizontal;
    }

    /**
     * Returns the horizontal quiet zone (white space) added to the left and to the right of this symbol.
     * The default value is {@code 0}.
     *
     * @return the horizontal quiet zone (white space) added to the left and to the right of this symbol
     */
    public int getQuietZoneHorizontal() {
        return quietZoneHorizontal;
    }

    /**
     * Sets the vertical quiet zone (white space) added above and below this symbol.
     * The default value is {@code 0}.
     *
     * @param quietZoneVertical the vertical quiet zone (white space) added above and below this symbol
     */
    public void setQuietZoneVertical(int quietZoneVertical) {
        this.quietZoneVertical = quietZoneVertical;
    }

    /**
     * Returns the vertical quiet zone (white space) added above and below this symbol.
     * The default value is {@code 0}.
     *
     * @return the vertical quiet zone (white space) added above and below this symbol
     */
    public int getQuietZoneVertical() {
        return quietZoneVertical;
    }

    /**
     * <p>Sets the font to use to render the human-readable text. This is an alternative to setting the
     * {@link #setFontName(String) font name} and {@link #setFontSize(int) font size} separately. May
     * allow some applications to avoid the use of {@link GraphicsEnvironment#registerFont(Font)}
     * when using the {@link Java2DRenderer}.
     *
     * <p>Do not use this method in combination with {@link #setFontName(String)} or {@link #setFontSize(int)}.
     *
     * @param font the font to use to render the human-readable text
     */
    public void setFont(Font font) {
        this.font = font;
        this.fontName = font.getFontName();
        this.fontSize = font.getSize();
    }

    /**
     * Returns the font to use to render the human-readable text.
     *
     * @return the font to use to render the human-readable text
     */
    public Font getFont() {
        return font;
    }

    /**
     * <p>Sets the name of the font to use to render the human-readable text (default value is {@code Helvetica}).
     * The specified font name needs to be registered via {@link GraphicsEnvironment#registerFont(Font)} if you are
     * using the {@link Java2DRenderer}. In order to set the font without registering the font with the graphics
     * environment when using the {@link Java2DRenderer}, you may need to use {@link #setFont(Font)} instead.
     *
     * <p>Use this method in combination with {@link #setFontSize(int)}.
     *
     * <p>Do not use this method in combination with {@link #setFont(Font)}.
     *
     * @param fontName the name of the font to use to render the human-readable text
     */
    public void setFontName(String fontName) {
        this.fontName = Objects.requireNonNull(fontName, "font name may not be null");
        this.font = null;
    }

    /**
     * Returns the name of the font to use to render the human-readable text.
     *
     * @return the name of the font to use to render the human-readable text
     */
    public String getFontName() {
        return fontName;
    }

    /**
     * <p>Sets the size of the font to use to render the human-readable text (default value is {@code 8}).
     *
     * <p>Use this method in combination with {@link #setFontName(String)}.
     *
     * <p>Do not use this method in combination with {@link #setFont(Font)}.
     *
     * @param fontSize the size of the font to use to render the human-readable text
     */
    public void setFontSize(int fontSize) {
        this.fontSize = fontSize;
        this.font = null;
    }

    /**
     * Returns the size of the font to use to render the human-readable text.
     *
     * @return the size of the font to use to render the human-readable text
     */
    public int getFontSize() {
        return fontSize;
    }

    /**
     * Gets the width of the encoded symbol, including the horizontal quiet zone.
     *
     * @return the width of the encoded symbol
     */
    public int getWidth() {
        return symbolWidth + (2 * quietZoneHorizontal);
    }

    /**
     * Returns the height of the symbol, including the human-readable text, if any, as well as the vertical
     * quiet zone. This height is an approximation, since it is calculated without access to a font engine.
     *
     * @return the height of the symbol, including the human-readable text, if any, as well as the vertical
     *         quiet zone
     */
    public int getHeight() {
        return symbolHeight + getHumanReadableHeight() + (2 * quietZoneVertical);
    }

    /**
     * Returns the height of the human-readable text, including the space between the text and other symbols.
     * This height is an approximation, since it is calculated without access to a font engine.
     *
     * @return the height of the human-readable text
     */
    public int getHumanReadableHeight() {
        if (texts.isEmpty()) {
            return 0;
        } else {
            return getTheoreticalHumanReadableHeight();
        }
    }

    /**
     * Returns the height of the human-readable text, assuming this symbol had human-readable text.
     *
     * @return the height of the human-readable text, assuming this symbol had human-readable text
     */
    protected int getTheoreticalHumanReadableHeight() {
        return (int) Math.ceil(fontSize * 1.2); // 0.2 space between bars and text
    }

    /**
     * Returns a human readable summary of the decisions made by the encoder when creating a symbol.
     *
     * @return a human readable summary of the decisions made by the encoder when creating a symbol
     */
    public String getEncodeInfo() {
        return encodeInfo.toString();
    }

    /**
     * Forces this symbol to use a specific ECI mode, rather than allowing the ECI mode to be chosen
     * automatically. It is usually recommended that you allow the system to choose the ECI mode
     * automatically, instead of setting it explicitly. If you do need to set the ECI mode explicitly
     * for some reason, you may specify any of the following values:
     *
     * <ul>
     * <li>0 (IBM437)</li>
     * <li>1 (ISO 8859-1)</li>
     * <li>2 (IBM437)</li>
     * <li>3 (ISO 8859-1, the default and most commonly used value)</li>
     * <li>4 (ISO 8859-2)</li>
     * <li>5 (ISO 8859-3)</li>
     * <li>6 (ISO 8859-4)</li>
     * <li>7 (ISO 8859-5)</li>
     * <li>8 (ISO 8859-6)</li>
     * <li>9 (ISO 8859-7)</li>
     * <li>10 (ISO 8859-8)</li>
     * <li>11 (ISO 8859-9)</li>
     * <li>12 (ISO 8859-10)</li>
     * <li>13 (ISO 8859-11)</li>
     * <li>15 (ISO 8859-13)</li>
     * <li>16 (ISO 8859-14)</li>
     * <li>17 (ISO 8859-15)</li>
     * <li>18 (ISO 8859-16)</li>
     * <li>20 (Shift JIS)</li>
     * <li>21 (Windows-1250)</li>
     * <li>22 (Windows-1251)</li>
     * <li>23 (Windows-1252)</li>
     * <li>24 (Windows-1256)</li>
     * <li>25 (UTF-16BE)</li>
     * <li>26 (UTF-8, another commonly used value)</li>
     * <li>27 (US-ASCII)</li>
     * <li>28 (Big5)</li>
     * <li>29 (GB2312)</li>
     * <li>30 (EUC-KR)</li>
     * <li>31 (GBK)</li>
     * <li>32 (GB18030)</li>
     * <li>33 (UTF-16LE)</li>
     * <li>34 (UTF-32BE)</li>
     * <li>35 (UTF-32LE)</li>
     * </ul>
     *
     * @param eciMode the ECI mode to force the symbol to use
     * @throws IllegalArgumentException if this symbology does not support ECI or an unsupported ECI mode is requested
     */
    public void setEciMode(int eciMode) {
        if (!supportsEci()) {
            throw new IllegalArgumentException("This symbology type does not support ECI");
        }
        boolean valid = EciMode.ECIS.stream().anyMatch(eci -> eci.mode == eciMode);
        if (!valid) {
            throw new IllegalArgumentException("Unsupported ECI mode: " + eciMode);
        }
        this.eciModeRequested = eciMode;
    }

    /**
     * Returns the ECI mode used by this symbol. The ECI mode is chosen automatically during encoding if
     * the symbol data type has been set to {@link DataType#ECI}, unless an ECI has been set explicitly
     * via {@link #setEciMode(int)}. If this symbol does not use ECI, this method will return {@code -1}.
     *
     * @return the ECI mode used by this symbol
     * @see #eciProcess()
     */
    public int getEciMode() {
        return eciMode != -1 ? eciMode : eciModeRequested;
    }

    /**
     * Returns {@code true} if this type of symbology supports ECI (Extended Channel Interpretation).
     *
     * @return {@code true} if this type of symbology supports ECI (Extended Channel Interpretation)
     */
    public boolean supportsEci() {
        return false;
    }

    /**
     * Sets the location of the human-readable text (default value is {@link HumanReadableLocation#BOTTOM}).
     *
     * @param humanReadableLocation the location of the human-readable text
     */
    public void setHumanReadableLocation(HumanReadableLocation humanReadableLocation) {
        this.humanReadableLocation = humanReadableLocation;
    }

    /**
     * Returns the location of the human-readable text.
     *
     * @return the location of the human-readable text
     */
    public HumanReadableLocation getHumanReadableLocation() {
        return humanReadableLocation;
    }

    /**
     * Sets the text alignment of the human-readable text (default value is {@link TextAlignment#CENTER}).
     *
     * @param humanReadableAlignment the text alignment of the human-readable text
     */
    public void setHumanReadableAlignment(TextAlignment humanReadableAlignment) {
        this.humanReadableAlignment = humanReadableAlignment;
    }

    /**
     * Returns the text alignment of the human-readable text.
     *
     * @return the text alignment of the human-readable text
     */
    public TextAlignment getHumanReadableAlignment() {
        return humanReadableAlignment;
    }

    /**
     * <p>Adds the specified rectangle to this symbol. If the specified rectangle cleanly
     * extends another rectangle immediately above it, the rectangles are instead merged,
     * so as to minimize the number of rectangles which must be instantiated and drawn.
     *
     * <p>IMPORTANT: Rectangle merging requires that rectangles be added in order, from
     * top to bottom.
     *
     * @param x the X position of the rectangle's left boundary
     * @param y the Y position of the rectangle's top boundary
     * @param w the width of the rectangle
     * @param h the height of the rectangle
     */
    protected void addRectangle(double x, double y, double w, double h) {

        // if this is a 1D linear barcode, exit early (nothing to merge vertically)
        if (rowCount == 1) {
            rectangles.add(new Rectangle(x, y, w, h));
            return;
        }

        // if this is a 2D barcode, try to merge rectangles
        Rectangle prev = prevRectangles.get(x);
        if (prev != null &&
            roughlyEqual(prev.width, w) &&
            roughlyEqual(prev.y + prev.height, y)) {
            prev.height += h;
        } else {
            Rectangle rect = new Rectangle(x, y, w, h);
            rectangles.add(rect);
            prevRectangles.put(rect.x, rect);
        }
    }

    /**
     * Variant of {@link #addRectangle(double, double, double, double)} which accepts
     * a rectangle directly. This method should only be used when the caller cannot
     * avoid eager rectangle creation.
     *
     * @param rect the rectangle to add
     */
    protected void addRectangle(Rectangle rect) {

        // if this is a 1D linear barcode, exit early (nothing to merge vertically)
        if (rowCount == 1) {
            rectangles.add(rect);
            return;
        }

        // if this is a 2D barcode, try to merge rectangles
        Rectangle prev = prevRectangles.get(rect.x);
        if (prev != null &&
            roughlyEqual(prev.width, rect.width) &&
            roughlyEqual(prev.y + prev.height, rect.y)) {
            prev.height += rect.height;
        } else {
            rectangles.add(rect);
            prevRectangles.put(rect.x, rect);
        }
    }

    /**
     * <p>Removes the existing rectangles from this symbol and replaces them with the
     * specified rectangles. If any rectangles can be merged, they are merged during
     * this process.
     *
     * <p>IMPORTANT: Rectangle merging requires that rectangles are ordered from top
     * to bottom.
     *
     * @param rects the new rectangles
     */
    protected void setRectangles(List< Rectangle > rects) {

        rectangles.clear();
        prevRectangles.clear();

        for (Rectangle rect : rects) {
            addRectangle(rect);
        }
    }

    /**
     * Returns render information about the rectangles in this symbol.
     *
     * @return render information about the rectangles in this symbol
     */
    public List< Rectangle > getRectangles() {
        return rectangles;
    }

    /**
     * Returns render information about the text elements in this symbol.
     *
     * @return render information about the text elements in this symbol
     */
    public List< TextBox > getTexts() {
        return texts;
    }

    /**
     * Returns render information about the hexagons in this symbol.
     *
     * @return render information about the hexagons in this symbol
     */
    public List< Hexagon > getHexagons() {
        return hexagons;
    }

    /**
     * Returns render information about the target circles in this symbol.
     *
     * @return render information about the target circles in this symbol
     */
    public List< Circle > getTarget() {
        return target;
    }

    /**
     * Converts the specified binary string into a pattern string, which encodes the
     * sizes of alternating bars and spaces.
     *
     * @param bin the binary string
     * @return the corresponding pattern string
     */
    protected static String bin2pat(CharSequence bin) {
        return bin2pat(bin, new StringBuilder(bin.length()));
    }

    /**
     * Converts the specified binary string into a pattern string, which encodes the
     * sizes of alternating bars and spaces.
     *
     * @param bin the binary string
     * @param pat the string builder to use as a scratch pad
     * @return the corresponding pattern string
     */
    protected static String bin2pat(CharSequence bin, StringBuilder pat) {

        int len = 0;
        char prev = '1';
        pat.setLength(0); // reset

        for (int i = 0; i < bin.length(); i++) {
            char val = bin.charAt(i);
            if (val == prev) {
                len++;
            } else {
                pat.append((char) (len + '0'));
                prev = val;
                len = 1;
            }
        }

        pat.append((char) (len + '0'));
        return pat.toString();
    }

    /**
     * Converts the specified binary array into a pattern string, which encodes the
     * sizes of the alternating bars and spaces.
     *
     * @param bin the binary array
     * @param index the start index
     * @param size the number of bits to convert
     * @param pat the string builder to use as a scratch pad
     * @return the corresponding pattern string
     */
    protected static String bin2pat(int[] bin, int index, int size, StringBuilder pat) {

        int len = 0;
        int prev = 1;
        int end = index + size;
        pat.setLength(0); // reset

        for (int i = index; i < end; i++) {
            int val = bin[i] & 0x01;
            if (val == prev) {
                len++;
            } else {
                pat.append((char) (len + '0'));
                prev = val;
                len = 1;
            }
        }

        pat.append((char) (len + '0'));
        return pat.toString();
    }

    /**
     * Converts the specified binary array into a pattern string, which encodes the
     * sizes of the alternating bars and spaces.
     *
     * @param bin the binary array
     * @param index the start index
     * @param size the number of bits to convert
     * @param pat the string builder to use as a scratch pad
     * @return the corresponding pattern string
     */
    protected static String bin2pat(boolean[] bin, int index, int size, StringBuilder pat) {

        int len = 0;
        boolean prev = true;
        int end = index + size;
        pat.setLength(0); // reset

        for (int i = index; i < end; i++) {
            boolean val = bin[i];
            if (val == prev) {
                len++;
            } else {
                pat.append((char) (len + '0'));
                prev = val;
                len = 1;
            }
        }

        pat.append((char) (len + '0'));
        return pat.toString();
    }

    /**
     * Sets whether or not empty content is allowed. Some symbologies may be able to generate empty symbols when no data is
     * present, though this is not usually desired behavior. The default value is {@code false} (no empty content allowed).
     *
     * @param emptyContentAllowed whether or not empty content is allowed
     */
    public void setEmptyContentAllowed(boolean emptyContentAllowed) {
        this.emptyContentAllowed = emptyContentAllowed;
    }

    /**
     * Returns whether or not empty content is allowed.
     *
     * @return whether or not empty content is allowed
     */
    public boolean getEmptyContentAllowed() {
        return emptyContentAllowed;
    }

    /**
     * Sets the data to be encoded and triggers encoding. Input data will be assumed
     * to be of the type set by {@link #setDataType(DataType)}.
     *
     * @param data the data to encode
     * @throws OkapiException if no data or data is invalid
     */
    public void setContent(String data) {

        if (readerInit && inputDataType == DataType.GS1) {
            throw new OkapiInputException("Cannot use both GS1 mode and Reader Initialisation");
        }

        if (data == null) {
            data = "";
        }

        if (data.contains(FNC1_STRING) && !supportsFnc1()) {
            throw new OkapiInputException("This symbology type does not support direct use of FNC1");
        } else if (data.contains(FNC2_STRING) && !supportsFnc2()) {
            throw new OkapiInputException("This symbology type does not support direct use of FNC2");
        } else if (data.contains(FNC3_STRING) && !supportsFnc3()) {
            throw new OkapiInputException("This symbology type does not support direct use of FNC3");
        } else if (data.contains(FNC4_STRING) && !supportsFnc4()) {
            throw new OkapiInputException("This symbology type does not support direct use of FNC4");
        }

        encodeInfo.setLength(0); // clear

        switch (inputDataType) {
            case GS1:
                content = Gs1.verify(data, FNC1_STRING);
                readable = data.replace('[', '(').replace(']', ')');
                break;
            case HIBC:
                content = hibcProcess(data);
                break;
            default:
                content = data;
                break;
        }

        if (content.isEmpty() && !emptyContentAllowed) {
            throw new OkapiInputException("No input data");
        }

        encode();
        plotSymbol();

        infoLine("Shapes: ", rectangles.size() + hexagons.size() + target.size());
    }

    /**
     * Returns {@code true} if this symbology allows the user to embed {@link #FNC1_STRING} directly in the content.
     *
     * @return {@code true} if this symbology allows the user to embed {@link #FNC1_STRING} directly in the content
     */
    protected boolean supportsFnc1() {
        return supportsGs1();
    }

    /**
     * Returns {@code true} if this symbology allows the user to embed {@link #FNC2_STRING} directly in the content.
     *
     * @return {@code true} if this symbology allows the user to embed {@link #FNC2_STRING} directly in the content
     */
    protected boolean supportsFnc2() {
        return false;
    }

    /**
     * Returns {@code true} if this symbology allows the user to embed {@link #FNC3_STRING} directly in the content.
     *
     * @return {@code true} if this symbology allows the user to embed {@link #FNC3_STRING} directly in the content
     */
    protected boolean supportsFnc3() {
        return false;
    }

    /**
     * Returns {@code true} if this symbology allows the user to embed {@link #FNC4_STRING} directly in the content.
     *
     * @return {@code true} if this symbology allows the user to embed {@link #FNC4_STRING} directly in the content
     */
    protected boolean supportsFnc4() {
        return false;
    }

    /**
     * Returns the content encoded by this symbol.
     *
     * @return the content encoded by this symbol
     */
    public String getContent() {
        return content;
    }

    /**
     * Returns the human-readable text for this symbol.
     *
     * @return the human-readable text for this symbol
     */
    public String getHumanReadableText() {
        return readable;
    }

    /**
     * Chooses the ECI mode most suitable for the content of this symbol and uses it to encode the input data.
     */
    protected void eciProcess() {

        assert supportsEci();

        EciMode eci = determineEci(content, eciModeRequested); // ECI mode may be implicit or explicit

        eciMode = eci.mode;
        inputData = toBytes(content, eci.charset);

        if (inputData == null) {
            // user chose the ECI mode explicitly and it can't encode the provided data
            throw new OkapiInputException("Unable to encode the provided data using the requested ECI mode");
        }

        infoLine("ECI Mode: ", eci.mode);
        infoLine("ECI Charset: ", eci.charset.name());
    }

    /**
     * Determines the ECI that should be used to encode the specified content.
     */
    protected static EciMode determineEci(String content, int eciMode) {

        EciMode eci;
        if (eciMode != -1) {
            // user chose the ECI mode explicitly
            eci = EciMode.ECIS.stream().filter(e -> e.mode == eciMode).findFirst().orElse(EciMode.NONE);
        } else {
            // detect the ECI mode automatically
            eci = EciMode.chooseFor(content);
        }

        if (EciMode.NONE.equals(eci)) {
            throw new OkapiInputException("Unable to determine ECI mode");
        }

        return eci;
    }

    /**
     * Encodes the specified string to bytes using the specified character set. If the string
     * contains FNC escape sequences, FNC values are inserted. If the string cannot be encoded
     * using the specified character set, this method returns {@code null}.
     */
    protected static int[] toBytes(String s, Charset charset, int... suffix) {

        if (ISO_8859_1.equals(charset)) {
            // performance optimization: no encoder instantiation, no FNC string
            // byte conversion, no input string byte conversion
            return toBytesAsciiOrLatin1(s, 0xFF, suffix);
        }

        if (US_ASCII.equals(charset)) {
            // performance optimization: no encoder instantiation, no FNC string
            // byte conversion, no input string byte conversion
            return toBytesAsciiOrLatin1(s, 0x7F, suffix);
        }

        if (!charset.newEncoder().canEncode(s)) {
            return null;
        }

        byte[] fnc1 = FNC1_STRING.getBytes(charset);
        byte[] fnc2 = FNC2_STRING.getBytes(charset);
        byte[] fnc3 = FNC3_STRING.getBytes(charset);
        byte[] fnc4 = FNC4_STRING.getBytes(charset);

        byte[] bytes = s.getBytes(charset);
        int[] data = new int[bytes.length + suffix.length];

        int i = 0, j = 0;
        for (; i < bytes.length; i++, j++) {
            if (containsAt(bytes, fnc1, i)) {
                data[j] = FNC1;
                i += fnc1.length - 1;
            } else if (containsAt(bytes, fnc2, i)) {
                data[j] = FNC2;
                i += fnc2.length - 1;
            } else if (containsAt(bytes, fnc3, i)) {
                data[j] = FNC3;
                i += fnc3.length - 1;
            } else if (containsAt(bytes, fnc4, i)) {
                data[j] = FNC4;
                i += fnc4.length - 1;
            } else {
                data[j] = bytes[i] & 0xff;
            }
        }

        System.arraycopy(suffix, 0, data, j, suffix.length);
        j += suffix.length;

        if (j < data.length) {
            data = Arrays.copyOf(data, j);
        }

        return data;
    }

    /**
     * This is a faster version of {@link #toBytes(String, Charset, int...)} for ASCII and ISO-8859-1.
     */
    private static int[] toBytesAsciiOrLatin1(String s, int max, int... suffix) {

        int len = s.length();
        int[] data = new int[len + suffix.length];

        int i = 0, j = 0;
        for (; i < len; i++, j++) {
            char c = s.charAt(i);
            if (c > max) {
                return null;
            }
            if (c == '\\') {
                if (s.startsWith(FNC1_STRING, i)) {
                    data[j] = FNC1;
                    i += FNC1_STRING.length() - 1;
                    continue;
                } else if (s.startsWith(FNC2_STRING, i)) {
                    data[j] = FNC2;
                    i += FNC2_STRING.length() - 1;
                    continue;
                } else if (s.startsWith(FNC3_STRING, i)) {
                    data[j] = FNC3;
                    i += FNC3_STRING.length() - 1;
                    continue;
                } else if (s.startsWith(FNC4_STRING, i)) {
                    data[j] = FNC4;
                    i += FNC4_STRING.length() - 1;
                    continue;
                }
            }
            data[j] = c;
        }

        System.arraycopy(suffix, 0, data, j, suffix.length);
        j += suffix.length;

        if (j < data.length) {
            data = Arrays.copyOf(data, j);
        }

        return data;
    }

    /**
     * Encodes the barcode content, building the internal representation of the encoded content.
     */
    protected abstract void encode();

    /**
     * Plots the symbol, transforming the encoded internal representation into graphical elements.
     */
    protected void plotSymbol() {
        double x, y, w, h;
        boolean black;

        resetPlotElements();

        int baseY;
        if (humanReadableLocation == TOP && !readable.isEmpty()) {
            baseY = getTheoreticalHumanReadableHeight();
        } else {
            baseY = 0;
        }

        h = 0;
        y = baseY;

        for (int yBlock = 0; yBlock < rowCount; yBlock++) {
            black = true;
            x = 0;
            h = rowHeight[yBlock];
            String p = pattern[yBlock];
            for (int xBlock = 0; xBlock < p.length(); xBlock++) {
                char c = p.charAt(xBlock);
                w = getModuleWidth(c - '0') * moduleWidth;
                if (black) {
                    if (w != 0 && h != 0) {
                        addRectangle(x, y, w, h);
                    }
                    if (x + w > symbolWidth) {
                        symbolWidth = (int) Math.ceil(x + w);
                    }
                }
                black = !black;
                x += w;
            }
            if ((y - baseY + h) > symbolHeight) {
                symbolHeight = (int) Math.ceil(y - baseY + h);
            }
            y += h;
        }

        if (humanReadableLocation != NONE && !readable.isEmpty()) {
            double baseline;
            if (humanReadableLocation == TOP) {
                baseline = fontSize;
            } else {
                baseline = symbolHeight + fontSize;
            }
            texts.add(new TextBox(0, baseline, symbolWidth, readable, humanReadableAlignment));
        }
    }

    /**
     * Resets the internal graphical elements, so that they can be reused. This allows
     * a single symbol instance to be reused to encode multiple barcodes.
     */
    protected void resetPlotElements() {

        symbolHeight = 0;
        symbolWidth = 0;
        texts.clear();
        hexagons.clear();
        target.clear();
        rectangles.clear();
        prevRectangles.clear();

        ensurePlotElementCapacity();
    }

    /**
     * This is a performance optimization. We want to avoid resizing the rectangle list repeatedly, so we pre-calculate
     * its maximum size and pre-allocate the necessary space.
     */
    protected void ensurePlotElementCapacity() {
        int max = 0;
        for (int i = 0; i < rowCount; i++) {
            max += (pattern[i].length() + 1) / 2;
        }
        rectangles.ensureCapacity(max);
    }

    /**
     * Returns the module width to use for the specified original module width, taking into account any module width ratio
     * customizations. Intended to be overridden by subclasses that support such module width ratio customization.
     *
     * @param originalWidth the original module width
     * @return the module width to use for the specified original module width
     */
    protected double getModuleWidth(int originalWidth) {
        return originalWidth;
    }

    /**
     * Adds the HIBC prefix and check digit to the specified data, returning the resultant data string.
     *
     * @see <a href="https://sourceforge.net/p/zint/code/ci/master/tree/backend/library.c">Corresponding Zint code</a>
     */
    private String hibcProcess(String source) {

        // HIBC 2.6 allows up to 110 characters, not including the "+" prefix or the check digit
        if (source.length() > 110) {
            throw new OkapiInputException("Data too long for HIBC LIC");
        }

        source = source.toUpperCase(Locale.ROOT);
        if (!source.matches("[A-Z0-9-\\. \\$/+\\%]+?")) {
            throw OkapiInputException.invalidCharactersInInput();
        }

        int counter = 41;
        for (int i = 0; i < source.length(); i++) {
            counter += positionOf(source.charAt(i), HIBC_CHAR_TABLE);
        }
        counter = counter % 43;

        char checkDigit = HIBC_CHAR_TABLE[counter];

        infoLine("HIBC Check Digit Counter: ", counter);
        infoLine("HIBC Check Digit: ", checkDigit);

        return "+" + source + checkDigit;
    }

    /**
     * Returns the intermediate coding of this bar code. Symbol types that use the test
     * infrastructure should override this method.
     *
     * @return the intermediate coding of this bar code
     */
    protected int[] getCodewords() {
        throw new UnsupportedOperationException();
    }

    /**
     * Returns this bar code's pattern, converted into a set of corresponding codewords.
     * Useful for bar codes that encode their content as a pattern.
     *
     * @param size the number of digits in each codeword
     * @return this bar code's pattern, converted into a set of corresponding codewords
     */
    protected int[] getPatternAsCodewords(int size) {
        if (size >= 10) {
            throw new IllegalArgumentException("Pattern groups of 10 or more digits are likely to be too large to parse as integers.");
        }
        if (pattern == null || pattern.length == 0) {
            return new int[0];
        } else {
            int count = (int) Math.ceil(pattern[0].length() / (double) size);
            int[] codewords = new int[pattern.length * count];
            for (int i = 0; i < pattern.length; i++) {
                String row = pattern[i];
                for (int j = 0; j < count; j++) {
                    int substringStart = j * size;
                    int substringEnd = Math.min((j + 1) * size, row.length());
                    codewords[(i * count) + j] = Integer.parseInt(row.substring(substringStart, substringEnd));
                }
            }
            return codewords;
        }
    }

    protected void info(int i) {
        encodeInfo.append(i);
    }

    protected void info(char c) {
        encodeInfo.append(c);
    }

    protected void info(CharSequence s) {
        encodeInfo.append(s);
    }

    protected void infoSpace(int i) {
        encodeInfo.append(i).append(' ');
    }

    protected void infoSpace(char c) {
        encodeInfo.append(c).append(' ');
    }

    protected void infoLine(CharSequence s) {
        encodeInfo.append(s).append('\n');
    }

    protected void infoLine(int i) {
        encodeInfo.append(i).append('\n');
    }

    protected void infoLine(CharSequence s1, CharSequence s2) {
        encodeInfo.append(s1).append(s2).append('\n');
    }

    protected void infoLine(CharSequence s, char c) {
        encodeInfo.append(s).append(c).append('\n');
    }

    protected void infoLine(CharSequence s, int i) {
        encodeInfo.append(s).append(i).append('\n');
    }

    protected void infoLine(CharSequence s, boolean b) {
        encodeInfo.append(s).append(b).append('\n');
    }

    protected void infoLine() {
        encodeInfo.append('\n');
    }

    /**
     * Splits the specified data so that it will fit across N symbols configured like the test symbol.
     * Uses binary search instead of linear search, for performance reasons.
     *
     * @param <T> the type of symbol
     * @param data the data to split
     * @param testSymbol the test symbol
     * @param check custom logic to check whether a symbol fits or not
     * @param max the maximum number of symbols to allow
     * @return the split data
     */
    protected static < T extends Symbol > List< String > split(String data, T testSymbol, FitsCheck< T > check, int max) {

        List< String > split = new ArrayList<>();

        while (!data.isEmpty()) {
            int low = 0;
            int high = data.length();
            while (low <= high) {
                int mid = (low + high) >>> 1;
                String candidate = data.substring(0, mid);
                if (check.fits(candidate, testSymbol, false)) {
                    low = mid + 1;
                } else {
                    high = mid - 1;
                }
            }
            if (high == 0) {
                throw new OkapiInputException("The specified template is too small to hold both data and structured append metadata");
            }
            split.add(data.substring(0, high));
            data = data.substring(high);
        }

        if (!split.isEmpty()) {
            String last = split.get(split.size() - 1);
            if (!check.fits(last, testSymbol, true)) {
                int end = last.length() - 1;
                if (end > 0) {
                    split.set(split.size() - 1, last.substring(0, end));
                    split.add(last.substring(end));
                } else {
                    throw new OkapiInputException("The specified template is too small to hold both data and structured append metadata");
                }
            }
        }

        if (split.size() > max) {
            throw new OkapiInputException("The specified template is too small to hold both data and structured append metadata");
        }

        return split;
    }

    /**
     * Checks whether or not the specified data fits into the specified symbol.
     */
    @FunctionalInterface
    protected interface FitsCheck< T extends Symbol > {
        boolean fits(String data, T testSymbol, boolean last);
    }
}
