import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.font.FontRenderContext;
import java.awt.font.LineMetrics;
import java.awt.geom.Rectangle2D;

/**
 * Kalkulator marginesów wykresu inspirowany modelem MATLAB (OuterPosition -> TightInset -> Position).
 * Oblicza bezpieczny obszar rysowania danych (plotArea) na podstawie wymiarów okna,
 * rozmiarów fontów (tytuł, etykiety osi, wartości na osiach) oraz własnych odstępów użytkownika.
 * Nie wymaga żadnych zewnętrznych bibliotek (czyste java.awt).
 */
public class PlotMarginCalculator {

    private static final FontRenderContext DEFAULT_FRC = new FontRenderContext(null, true, true);

    private Font titleFont = new Font("SansSerif", Font.BOLD, 16);
    private Font axisLabelFont = new Font("SansSerif", Font.PLAIN, 13);
    private Font tickFont = new Font("SansSerif", Font.PLAIN, 11);

    private String title = "";
    private String xLabel = "";
    private String yLabel = "";

    // Przykładowe (najdłuższe spodziewane) teksty podziałki do oszacowania miejsca przy osiach
    private String sampleYTick = "-100.00";
    private String sampleXTick = "100.00";

    private int tickLengthPx = 5;
    private int elementGapPx = 6;
    private int minPlotSizePx = 40;

    // Dodatkowy margines użytkownika w pikselach (góra, lewo, dół, prawo)
    private Insets userPadding = new Insets(10, 10, 10, 10);

    // Procentowy "oddech" względem rozmiaru okna (odpowiednik LooseInset w MATLABie, np. 0.02 = 2%)
    private double horizontalWindowRatio = 0.02;
    private double verticalWindowRatio = 0.02;

    /**
     * Wynik obliczeń układu wykresu dla zadanej wielkości okna.
     */
    public static final class PlotLayout {
        private final Insets margins;
        private final Rectangle plotArea;

        private PlotLayout(Insets margins, Rectangle plotArea) {
            this.margins = margins;
            this.plotArea = plotArea;
        }

        /** Zwraca wyliczone marginesy (top, left, bottom, right) w pikselach. */
        public Insets getMargins() {
            return new Insets(margins.top, margins.left, margins.bottom, margins.right);
        }

        /** Zwraca wewnętrzny prostokąt, w którym należy rysować same dane i siatkę wykresu. */
        public Rectangle getPlotArea() {
            return new Rectangle(plotArea);
        }
    }

    /**
     * Oblicza marginesy oraz obszar wykresu z użyciem kontekstu Graphics2D (najdokładniejszy pomiar fontów).
     */
    public PlotLayout calculate(Graphics2D g2d, int windowWidth, int windowHeight) {
        FontRenderContext frc = (g2d != null) ? g2d.getFontRenderContext() : DEFAULT_FRC;
        return calculateInternal(frc, windowWidth, windowHeight);
    }

    /**
     * Oblicza marginesy oraz obszar wykresu bez kontekstu Graphics2D (np. przed paintComponent).
     */
    public PlotLayout calculate(int windowWidth, int windowHeight) {
        return calculateInternal(DEFAULT_FRC, windowWidth, windowHeight);
    }

    private PlotLayout calculateInternal(FontRenderContext frc, int windowWidth, int windowHeight) {
        int safeW = Math.max(0, windowWidth);
        int safeH = Math.max(0, windowHeight);

        // Wymiary tekstów podziałki (tick labels)
        String yTickProbe = isBlank(sampleYTick) ? "0" : sampleYTick;
        String xTickProbe = isBlank(sampleXTick) ? "0" : sampleXTick;

        double yTickWidth = getTextWidth(tickFont, yTickProbe, frc);
        double yTickHeight = getTextHeight(tickFont, yTickProbe, frc);
        double xTickWidth = getTextWidth(tickFont, xTickProbe, frc);
        double xTickHeight = getTextHeight(tickFont, xTickProbe, frc);

        // 1. TightInset (miejsce wymagane ściśle przez opisy i podziałkę - jak w MATLABie)
        long tightTop = (long) Math.ceil(yTickHeight / 2.0);
        if (!isBlank(title)) {
            long titleSpace = (long) Math.ceil(getTextHeight(titleFont, title, frc)) + 2L * elementGapPx;
            tightTop = Math.max(tightTop, titleSpace);
        }

        long tightBottom = (long) tickLengthPx + elementGapPx + (long) Math.ceil(xTickHeight);
        if (!isBlank(xLabel)) {
            tightBottom += (long) elementGapPx + (long) Math.ceil(getTextHeight(axisLabelFont, xLabel, frc));
        }

        long tightLeft = (long) tickLengthPx + elementGapPx + (long) Math.ceil(yTickWidth);
        if (!isBlank(yLabel)) {
            // Etykieta osi Y jest obrócona o 90 stopni, więc jej wysokość tekstowa zabiera szerokość z lewej strony
            tightLeft += (long) elementGapPx + (long) Math.ceil(getTextHeight(axisLabelFont, yLabel, frc));
        }

        // Połowa szerokości skrajnej etykiety osi X chroni ją przed ucięciem przy prawej krawędzi
        long tightRight = (long) Math.ceil(xTickWidth / 2.0);

        // 2. Odstęp zależny od rozmiaru okna + własny odstęp użytkownika (userPadding)
        long extraHoriz = Math.round(safeW * horizontalWindowRatio);
        long extraVert = Math.round(safeH * verticalWindowRatio);

        long rawTop = tightTop + extraVert + userPadding.top;
        long rawBottom = tightBottom + extraVert + userPadding.bottom;
        long rawLeft = tightLeft + extraHoriz + userPadding.left;
        long rawRight = tightRight + extraHoriz + userPadding.right;

        // 3. Zabezpieczenie przed zbyt małym oknem (proporcjonalne skalowanie marginesów bez ryzyka przepełnienia int)
        int targetMinW = Math.min(minPlotSizePx, safeW);
        int maxHorizontalMargins = safeW - targetMinW;
        int left;
        int right;
        long horizSum = rawLeft + rawRight;
        if (horizSum > maxHorizontalMargins) {
            if (horizSum > 0) {
                left = (int) ((rawLeft * maxHorizontalMargins) / horizSum);
                right = maxHorizontalMargins - left;
            } else {
                left = 0;
                right = 0;
            }
        } else {
            left = (int) rawLeft;
            right = (int) rawRight;
        }

        int targetMinH = Math.min(minPlotSizePx, safeH);
        int maxVerticalMargins = safeH - targetMinH;
        int top;
        int bottom;
        long vertSum = rawTop + rawBottom;
        if (vertSum > maxVerticalMargins) {
            if (vertSum > 0) {
                top = (int) ((rawTop * maxVerticalMargins) / vertSum);
                bottom = maxVerticalMargins - top;
            } else {
                top = 0;
                bottom = 0;
            }
        } else {
            top = (int) rawTop;
            bottom = (int) rawBottom;
        }

        int plotW = Math.max(0, safeW - left - right);
        int plotH = Math.max(0, safeH - top - bottom);

        Insets finalMargins = new Insets(top, left, bottom, right);
        Rectangle plotArea = new Rectangle(left, top, plotW, plotH);
        return new PlotLayout(finalMargins, plotArea);
    }

    private static double getTextWidth(Font font, String text, FontRenderContext frc) {
        if (font == null || isBlank(text)) {
            return 0.0;
        }
        Rectangle2D bounds = font.getStringBounds(text, frc);
        return Math.max(0.0, bounds.getWidth());
    }

    private static double getTextHeight(Font font, String text, FontRenderContext frc) {
        if (font == null || isBlank(text)) {
            return 0.0;
        }
        LineMetrics lm = font.getLineMetrics(text, frc);
        return Math.max(0.0, lm.getAscent() + lm.getDescent());
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    // --- Konfiguracja (Fluent API) ---

    public PlotMarginCalculator setTitle(String title, Font titleFont) {
        this.title = (title != null) ? title : "";
        if (titleFont != null) {
            this.titleFont = titleFont;
        }
        return this;
    }

    public PlotMarginCalculator setTitle(String title) {
        this.title = (title != null) ? title : "";
        return this;
    }

    public PlotMarginCalculator setTitleFont(Font titleFont) {
        if (titleFont != null) {
            this.titleFont = titleFont;
        }
        return this;
    }

    public PlotMarginCalculator setAxisLabels(String xLabel, String yLabel, Font axisLabelFont) {
        this.xLabel = (xLabel != null) ? xLabel : "";
        this.yLabel = (yLabel != null) ? yLabel : "";
        if (axisLabelFont != null) {
            this.axisLabelFont = axisLabelFont;
        }
        return this;
    }

    public PlotMarginCalculator setAxisLabels(String xLabel, String yLabel) {
        this.xLabel = (xLabel != null) ? xLabel : "";
        this.yLabel = (yLabel != null) ? yLabel : "";
        return this;
    }

    public PlotMarginCalculator setAxisLabelFont(Font axisLabelFont) {
        if (axisLabelFont != null) {
            this.axisLabelFont = axisLabelFont;
        }
        return this;
    }

    public PlotMarginCalculator setTickFont(Font tickFont) {
        if (tickFont != null) {
            this.tickFont = tickFont;
        }
        return this;
    }

    /**
     * Ustawia najdłuższe spodziewane etykiety wartości na osiach (np. "-1250.5", "2026-11"),
     * aby lewy i prawy margines nie ucinały liczb podziałki.
     */
    public PlotMarginCalculator setSampleTicks(String longestYTick, String longestXTick) {
        this.sampleYTick = (longestYTick != null) ? longestYTick : "";
        this.sampleXTick = (longestXTick != null) ? longestXTick : "";
        return this;
    }

    /**
     * Ustawia jednakowy własny odstęp użytkownika z każdej strony (w pikselach).
     */
    public PlotMarginCalculator setUserPadding(int uniformPx) {
        int safe = Math.max(0, uniformPx);
        this.userPadding = new Insets(safe, safe, safe, safe);
        return this;
    }

    /**
     * Ustawia indywidualny własny odstęp użytkownika (góra, lewo, dół, prawo w pikselach).
     */
    public PlotMarginCalculator setUserPadding(int top, int left, int bottom, int right) {
        this.userPadding = new Insets(
                Math.max(0, top),
                Math.max(0, left),
                Math.max(0, bottom),
                Math.max(0, right)
        );
        return this;
    }

    /**
     * Ustawia elastyczny margines zależny od wielkości okna (np. 0.03 = 3% szerokości/wysokości okna).
     */
    public PlotMarginCalculator setWindowRatioPadding(double horizontalRatio, double verticalRatio) {
        this.horizontalWindowRatio = sanitizeRatio(horizontalRatio);
        this.verticalWindowRatio = sanitizeRatio(verticalRatio);
        return this;
    }

    private static double sanitizeRatio(double ratio) {
        if (Double.isNaN(ratio) || ratio < 0.0) {
            return 0.0;
        }
        return Math.min(0.45, ratio);
    }

    public PlotMarginCalculator setTickLengthPx(int tickLengthPx) {
        this.tickLengthPx = Math.max(0, tickLengthPx);
        return this;
    }

    public PlotMarginCalculator setElementGapPx(int elementGapPx) {
        this.elementGapPx = Math.max(0, elementGapPx);
        return this;
    }

    public PlotMarginCalculator setMinPlotSizePx(int minPlotSizePx) {
        this.minPlotSizePx = Math.max(0, minPlotSizePx);
        return this;
    }
}
