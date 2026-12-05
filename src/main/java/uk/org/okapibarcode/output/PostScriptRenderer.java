/*
 * Copyright 2015 Robin Stuart, Daniel Gredler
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

package uk.org.okapibarcode.output;

import static java.nio.charset.StandardCharsets.UTF_8;
import static uk.org.okapibarcode.graphics.TextAlignment.CENTER;
import static uk.org.okapibarcode.graphics.TextAlignment.JUSTIFY;
import static uk.org.okapibarcode.util.Doubles.roughlyEqual;
import static uk.org.okapibarcode.util.Integers.normalizeRotation;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.util.Objects;

import uk.org.okapibarcode.backend.OkapiInternalException;
import uk.org.okapibarcode.backend.Symbol;
import uk.org.okapibarcode.graphics.Circle;
import uk.org.okapibarcode.graphics.Color;
import uk.org.okapibarcode.graphics.Hexagon;
import uk.org.okapibarcode.graphics.Rectangle;
import uk.org.okapibarcode.graphics.TextAlignment;
import uk.org.okapibarcode.graphics.TextBox;

/**
 * Renders symbologies to EPS (Encapsulated PostScript).
 *
 * @author <a href="mailto:rstuart114@gmail.com">Robin Stuart</a>
 * @author Daniel Gredler
 */
public final class PostScriptRenderer implements SymbolRenderer {

    /** Octal digits, for octal string conversion. */
    private static final char[] OCTAL_DIGITS = "01234567".toCharArray();

    /** The writer to render to. */
    private final Writer writer;

    /** The magnification factor to apply. */
    private final double magnification;

    /** The paper (background) color. */
    private final Color paper;

    /** The ink (foreground) color. */
    private final Color ink;

    /** The clockwise rotation of the symbol in degrees. */
    private final int rotation;

    /**
     * Creates a new PostScript renderer.
     *
     * @param writer the writer to render to
     * @param magnification the magnification factor to apply
     * @param paper the paper (background) color
     * @param ink the ink (foreground) color
     */
    public PostScriptRenderer(Writer writer, double magnification, Color paper, Color ink) {
        this(writer, magnification, paper, ink, 0);
    }

    /**
     * Creates a new PostScript renderer.
     *
     * @param writer the writer to render to
     * @param magnification the magnification factor to apply
     * @param paper the paper (background) color
     * @param ink the ink (foreground) color
     * @param rotation the clockwise rotation of the symbol in degrees (must be a multiple of 90)
     */
    public PostScriptRenderer(Writer writer, double magnification, Color paper, Color ink, int rotation) {
        this.writer = Objects.requireNonNull(writer);
        this.magnification = magnification;
        this.paper = Objects.requireNonNull(paper);
        this.ink = Objects.requireNonNull(ink);
        this.rotation = normalizeRotation(rotation);
    }

    /**
     * Creates a new PostScript renderer.
     *
     * @param out the output stream to render to
     * @param magnification the magnification factor to apply
     * @param paper the paper (background) color
     * @param ink the ink (foreground) color
     */
    public PostScriptRenderer(OutputStream out, double magnification, Color paper, Color ink) {
        this(out, magnification, paper, ink, 0);
    }

    /**
     * Creates a new PostScript renderer.
     *
     * @param out the output stream to render to
     * @param magnification the magnification factor to apply
     * @param paper the paper (background) color
     * @param ink the ink (foreground) color
     * @param rotation the clockwise rotation of the symbol in degrees (must be a multiple of 90)
     */
    public PostScriptRenderer(OutputStream out, double magnification, Color paper, Color ink, int rotation) {
        this(new BufferedWriter(new OutputStreamWriter(Objects.requireNonNull(out), UTF_8), 512),
             magnification, paper, ink, rotation);
    }

    /** {@inheritDoc} */
    @Override
    public void render(Symbol symbol) throws IOException {

        // All y dimensions are reversed because EPS origin (0,0) is at the bottom left, not top left

        String content = symbol.getContent();
        int width = (int) Math.ceil(symbol.getWidth() * magnification);
        int height = (int) Math.ceil(symbol.getHeight() * magnification);
        int marginX = (int) (symbol.getQuietZoneHorizontal() * magnification);
        int marginY = (int) (symbol.getQuietZoneVertical() * magnification);

        int rotatedHeight = height;
        int rotatedWidth = width;
        switch (rotation) {
            case 90:
            case 270:
                rotatedHeight = width;
                rotatedWidth = height;
                break;
            default:
                break;
        }

        try (CustomWriter writer = new CustomWriter(this.writer)) {

            // Header
            CharSequence title = cleanComment(content, "OkapiBarcode Generated Symbol");
            writer.append("%!PS-Adobe-3.0 EPSF-3.0\n");
            writer.append("%%Creator: OkapiBarcode\n");
            writer.append("%%Title: ").append(title).append('\n');
            writer.append("%%Pages: 0\n");
            writer.append("%%BoundingBox: 0 0 ").append(rotatedWidth).append(" ").append(rotatedHeight).append("\n");
            writer.append("%%EndComments\n");

            // Definitions
            writer.append("/TL { setlinewidth moveto lineto stroke } bind def\n");
            writer.append("/TC { moveto 0 360 arc 360 0 arcn fill } bind def\n");
            writer.append("/TH { 0 setlinewidth moveto lineto lineto lineto lineto lineto closepath fill } bind def\n");
            writer.append("/TB { 2 copy } bind def\n");
            writer.append("/TR { newpath 4 1 roll exch moveto 1 index 0 rlineto 0 exch rlineto neg 0 rlineto closepath fill } bind def\n");
            writer.append("/TE { pop pop } bind def\n");

            // Set orientation
            switch (rotation) {
                case 90:
                    writer.append("gsave\n")
                          .append(-rotation).append(".00 rotate\n")
                          .append(-width).append(".00 0.00 translate\n");
                    break;
                case 180:
                    writer.append("gsave\n")
                          .append(-rotation).append(".00 rotate\n")
                          .append(-width).append(".00 ").append(-height).append(".00 translate\n");
                    break;
                case 270:
                    writer.append("gsave\n")
                          .append(-rotation).append(".00 rotate\n")
                          .append("0.00 ").append(-height).append(".00 translate\n");
                    break;
                default:
                    break;
            }

            // Background
            writer.append("newpath\n");
            writer.append(ink.red / 255.0).append(" ")
                  .append(ink.green / 255.0).append(" ")
                  .append(ink.blue / 255.0).append(" setrgbcolor\n");
            writer.append(paper.red / 255.0).append(" ")
                  .append(paper.green / 255.0).append(" ")
                  .append(paper.blue / 255.0).append(" setrgbcolor\n");
            writer.append(height).append(".00 0.00 TB 0.00 ").append(width).append(".00 TR\n");

            // Rectangles
            for (int i = 0; i < symbol.getRectangles().size(); i++) {
                Rectangle rect = symbol.getRectangles().get(i);
                if (i == 0) {
                    writer.append("TE\n");
                    writer.append(ink.red / 255.0).append(" ")
                          .append(ink.green / 255.0).append(" ")
                          .append(ink.blue / 255.0).append(" setrgbcolor\n");
                    writer.append(rect.height * magnification).append(" ")
                          .append(height - ((rect.y + rect.height) * magnification) - marginY).append(" TB ")
                          .append((rect.x * magnification) + marginX).append(" ")
                          .append(rect.width * magnification).append(" TR\n");
                } else {
                    Rectangle prev = symbol.getRectangles().get(i - 1);
                    if (!roughlyEqual(rect.height, prev.height) || !roughlyEqual(rect.y, prev.y)) {
                        writer.append("TE\n");
                        writer.append(ink.red / 255.0).append(" ")
                              .append(ink.green / 255.0).append(" ")
                              .append(ink.blue / 255.0).append(" setrgbcolor\n");
                        writer.append(rect.height * magnification).append(" ")
                              .append(height - ((rect.y + rect.height) * magnification) - marginY).append(" ");
                    }
                    writer.append("TB ").append((rect.x * magnification) + marginX).append(" ").append(rect.width * magnification).append(" TR\n");
                }
            }

            // Text
            CharSequence fontName = cleanFontName(symbol.getFont() != null ? symbol.getFont().getPSName() : symbol.getFontName(), "Helvetica");
            for (int i = 0; i < symbol.getTexts().size(); i++) {
                TextBox text = symbol.getTexts().get(i);
                CharSequence string = cleanString(text.text);
                TextAlignment alignment = (text.alignment == JUSTIFY && text.text.length() == 1 ? CENTER : text.alignment);
                if (i == 0) {
                    writer.append("TE\n");
                    writer.append(ink.red / 255.0).append(" ")
                          .append(ink.green / 255.0).append(" ")
                          .append(ink.blue / 255.0).append(" setrgbcolor\n");
                }
                writer.append("matrix currentmatrix\n");
                writer.append("/").append(fontName).append(" findfont\n");
                writer.append(symbol.getFontSize() * magnification).append(" scalefont setfont\n");
                double y = height - (text.y * magnification) - marginY;
                switch (alignment) {
                    case LEFT:
                        double leftX = (magnification * text.x) + marginX;
                        writer.append(" 0 0 moveto ").append(leftX).append(" ").append(y)
                              .append(" translate 0.00 rotate 0 0 moveto\n");
                        writer.append(" (").append(string).append(") show\n");
                        break;
                    case JUSTIFY:
                        double textX = (magnification * text.x) + marginX;
                        double textW = (magnification * text.width);
                        writer.append(" 0 0 moveto ").append(textX).append(" ").append(y)
                              .append(" translate 0.00 rotate 0 0 moveto\n");
                        writer.append(" (").append(string).append(") dup stringwidth pop ")
                              .append(textW).append(" sub neg 1 index length 1 sub div 0")
                              .append(" 3 -1 roll ashow\n");
                        break;
                    case RIGHT:
                        double rightX = (magnification * text.x) + (magnification * text.width) + marginX;
                        writer.append(" 0 0 moveto ").append(rightX).append(" ").append(y)
                              .append(" translate 0.00 rotate 0 0 moveto\n");
                        writer.append(" (").append(string).append(") stringwidth\n");
                        writer.append("pop\n");
                        writer.append("-1 mul 0 rmoveto\n");
                        writer.append(" (").append(string).append(") show\n");
                        break;
                    case CENTER:
                        double centerX = (magnification * text.x) + (magnification * text.width / 2) + marginX;
                        writer.append(" 0 0 moveto ").append(centerX).append(" ").append(y)
                              .append(" translate 0.00 rotate 0 0 moveto\n");
                        writer.append(" (").append(string).append(") stringwidth\n");
                        writer.append("pop\n");
                        writer.append("-2 div 0 rmoveto\n");
                        writer.append(" (").append(string).append(") show\n");
                        break;
                    default:
                        throw new OkapiInternalException("Unknown alignment: " + alignment);
                }
                writer.append("setmatrix\n");
            }

            // Circles
            // Because MaxiCode size is fixed, this ignores magnification
            for (int i = 0; i < symbol.getTarget().size(); i += 2) {
                Circle circle1 = symbol.getTarget().get(i);
                Circle circle2 = symbol.getTarget().get(i + 1);
                if (i == 0) {
                    writer.append("TE\n");
                    writer.append(ink.red / 255.0).append(" ")
                          .append(ink.green / 255.0).append(" ")
                          .append(ink.blue / 255.0).append(" setrgbcolor\n");
                    writer.append(ink.red / 255.0).append(" ")
                          .append(ink.green / 255.0).append(" ")
                          .append(ink.blue / 255.0).append(" setrgbcolor\n");
                }
                double x1 = circle1.centreX;
                double x2 = circle2.centreX;
                double y1 = height - circle1.centreY;
                double y2 = height - circle2.centreY;
                double r1 = circle1.radius;
                double r2 = circle2.radius;
                writer.append(x1 + marginX)
                      .append(" ").append(y1 - marginY)
                      .append(" ").append(r1)
                      .append(" ").append(x2 + marginX)
                      .append(" ").append(y2 - marginY)
                      .append(" ").append(r2)
                      .append(" ").append(x2 + r2 + marginX)
                      .append(" ").append(y2 - marginY)
                      .append(" TC\n");
            }

            // Hexagons
            // Because MaxiCode size is fixed, this ignores magnification
            for (Hexagon hexagon : symbol.getHexagons()) {
                for (int j = 0; j < 6; j++) {
                    writer.append(hexagon.getX(j) + marginX).append(" ")
                          .append((height - hexagon.getY(j)) - marginY).append(" ");
                }
                writer.append(" TH\n");
            }

            // Restore original transformation if rotated
            if (rotation != 0) {
                writer.append("grestore\n");
            }

            // Footer
            writer.append("\nshowpage\n");
        }
    }

    /**
     * Removes new line and form feed characters from the specified string, since these signal
     * the end of a PostScript comment.
     *
     * @param s the comment text to sanitize
     * @param defaultValue the default value to use if the string contains no valid characters
     * @return the sanitized comment text
     */
    private static CharSequence cleanComment(String s, String defaultValue) {
        int len = s.length();
        StringBuilder output = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            char c = s.charAt(i);
            if (c != '\n' && c != '\r' && c != '\f') {
                output.append(c);
            }
        }
        return output.length() > 0 ? output : defaultValue;
    }

    /**
     * Escapes characters in the specified string which have special meaning when used in
     * PostScript literal text strings. Also escapes control characters using octal notation,
     * for maximum compatibility with PostScript readers.
     *
     * @param s the string text to sanitize
     * @return the sanitized string text
     */
    private static CharSequence cleanString(String s) {
        int len = s.length();
        StringBuilder output = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            char c = s.charAt(i);
            if (c == '\\' || c == '(' || c == ')') {
                output.append('\\').append(c); // requires escape
            } else if (c < ' ' || c == '\u007F') {
                output.append('\\').append(toOctal(c)); // ASCII control char
            } else {
                output.append(c); // normal char
            }
        }
        return output;
    }

    /**
     * Removes characters which cannot be included in PostScript font names from the specified
     * string.
     *
     * @param s the font name to sanitize
     * @param defaultValue the default value to use if the string contains no valid characters
     * @return the sanitized font name
     */
    private static CharSequence cleanFontName(String s, String defaultValue) {
        int len = s.length();
        StringBuilder output = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            char c = s.charAt(i);
            if (c >= '!' && c <= '~' &&
                c != '(' && c != ')' &&
                c != '<' && c != '>' &&
                c != '[' && c != ']' &&
                c != '{' && c != '}' &&
                c != '/' && c != '%') {
                output.append(c);
            }
        }
        output.setLength(Math.min(output.length(), 127));
        return output.length() > 0 ? output : defaultValue;
    }

    private static char[] toOctal(char c) {
        assert c <= 0xFF;
        return new char[] {
            OCTAL_DIGITS[c / 64],
            OCTAL_DIGITS[(c / 8) % 8],
            OCTAL_DIGITS[c % 8]
        };
    }
}
