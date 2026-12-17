import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

// Run from the project root after capturing the Compose scenes.
class Render {
    record Panel(String scene, int background, int accent, String english, String german) {}

    static final Panel[] panels = {
        new Panel("ringtone", 0x5542FA, 0xE5E0FF, "A ringtone for|every group", "Ein Klingelton|für jede Gruppe"),
        new Panel("groups", 0xB4E6D6, 0x125C51, "Your groups|at a glance", "Alle Gruppen|im Überblick"),
        new Panel("select", 0xE5E0FF, 0x4030B5, "Add several|people at once", "Mehrere Kontakte|auf einmal"),
        new Panel("search", 0xFFD6C2, 0x973F24, "Find contacts|by group", "Kontakte nach|Gruppe finden")
    };

    public static void main(String[] args) throws Exception {
        var font = Font.createFont(Font.TRUETYPE_FONT, Path.of("scripts/play/assets/BricolageGrotesque-ExtraBold.ttf").toFile());
        for (String locale : new String[]{"en-US", "de-DE"}) {
            feature(locale, font);
            for (String device : new String[]{"phone", "tablet"}) {
                var out = Files.createDirectories(Path.of("docs/play", locale, device));
                for (int i = 0; i < panels.length; i++) {
                    var panel = panels[i];
                    var input = Path.of("app/build/play-captures", locale, device, panel.scene + ".png");
                    var screen = ImageIO.read(input.toFile());
                    var tablet = device.equals("tablet");
                    int width = tablet ? 2304 : 1080;
                    int height = tablet ? 1296 : 1920;
                    if (screen.getWidth() != (tablet ? 2304 : 1170) || screen.getHeight() != (tablet ? 1296 : 2601)) {
                        throw new IOException("Unexpected capture dimensions for " + input);
                    }
                    var output = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
                    var g = output.createGraphics();
                    if (tablet) g.drawImage(screen, 0, 0, null);
                    else drawPhone(g, panel, locale.equals("de-DE") ? panel.german : panel.english, font, screen);
                    g.dispose();
                    ImageIO.write(output, "png", out.resolve("0" + (i + 1) + "-" + panel.scene + ".png").toFile());
                }
            }
        }
    }

    static void feature(String locale, Font font) throws IOException {
        boolean german = locale.equals("de-DE");
        var image = new BufferedImage(1024, 500, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(0x3522AD), 990, 490, new Color(0x5542FA)));
        g.fillRect(0, 0, 1024, 500);
        g.setStroke(new BasicStroke(2));
        g.setColor(new Color(0x29E5E0FF, true));
        for (int r = 190; r < 600; r += 21) g.drawOval(800-r, 250-r, r*2, r*2);

        var icon = ImageIO.read(Path.of("app/src/main/ic_launcher-playstore.png").toFile());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setClip(new RoundRectangle2D.Float(74, 113, 62, 62, 28, 28));
        g.drawImage(icon, 74, 113, 62, 62, null);
        g.setClip(null);
        g.setFont(font.deriveFont(30f));
        g.setColor(Color.WHITE);
        g.drawString("Contact Grouper", 150, 154);
        g.setFont(font.deriveFont(german ? 63f : 68f));
        g.drawString(german ? "Ein Klingelton" : "A ringtone for", 70, 249);
        g.setColor(new Color(0xA1F1D6));
        g.drawString(german ? "für jede Gruppe" : "every group", 70, 322);

        var names = german ? new String[]{"Familie", "Freunde", "Arbeit"} : new String[]{"Family", "Friends", "Work"};
        int[] colors = {0xFFCE94, 0xA1F1D6, 0xE5E0FF};
        for (int i = 0; i < 3; i++) {
            var card = (Graphics2D) g.create();
            card.translate(i == 1 ? 796 : 766, 137 + 113*i);
            card.rotate(Math.toRadians((i-1)*7));
            card.setColor(new Color(0x33102253, true));
            card.fillRoundRect(-147, -40, 294, 96, 46, 46);
            card.setColor(new Color(colors[i]));
            card.fillRoundRect(-147, -48, 294, 96, 46, 46);
            card.setColor(new Color(0x1B1740));
            card.fillOval(-123, -18, 18, 18);
            card.fillOval(-101, -14, 14, 14);
            card.fillRoundRect(-130, 4, 32, 15, 13, 13);
            card.fillRoundRect(-96, 4, 14, 13, 10, 10);
            card.setFont(font.deriveFont(32f));
            card.drawString(names[i], -65, 11);
            card.fillPolygon(new int[]{93, 122, 122, 93}, new int[]{-16,-22,-12,-6}, 4);
            for (int n = 0; n < 2; n++) {
                card.fillRect(93 + n*24, -12 - n*5, 5, 28);
                card.fillOval(81 + n*24, 9 - n*5, 17, 13);
            }
            card.dispose();
        }
        g.dispose();
        ImageIO.write(image, "png", Path.of("docs/play", locale, locale + "-feature.png").toFile());
    }

    static void drawPhone(Graphics2D g, Panel panel, String headline, Font font, BufferedImage screen) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        var background = new Color(panel.background);
        var accent = new Color(panel.accent);
        g.setColor(background);
        g.fillRect(0, 0, 1080, 1920);

        // Concentric sound waves radiate out from behind the content.
        g.setColor(new Color(panel.accent | 0x24000000, true));
        g.setStroke(new BasicStroke(6));
        for (int radius = 520; radius < 1150; radius += 46) {
            g.drawOval(540 - radius, 1450 - radius, radius * 2, radius * 2);
        }

        String[] lines = headline.split("\\|");
        g.setFont(font.deriveFont(112f));
        int longest = Math.max(g.getFontMetrics().stringWidth(lines[0]), g.getFontMetrics().stringWidth(lines[1]));
        float size = 112f * Math.min(1f, 930f / longest);
        g.setFont(font.deriveFont(size));
        for (int i = 0; i < lines.length; i++) {
            g.setColor(i == 1 ? accent : panel.scene.equals("ringtone") ? Color.WHITE : new Color(0x1B1740));
            g.drawString(lines[i], (1080 - g.getFontMetrics().stringWidth(lines[i])) / 2f, 193 + (i - 0.5f) * size);
        }

        int width = 688;
        int height = Math.round(width * screen.getHeight() / (float) screen.getWidth());
        int x = (1080 - width) / 2;
        int y = 330;
        for (int i = 32; i > 0; i--) {
            g.setColor(new Color(15, 25, 55, 2));
            g.fillRoundRect(x - i, y + 16 - i, width + 2 * i, height + 2 * i, 96 + 2 * i, 96 + 2 * i);
        }
        g.setColor(Color.WHITE);
        g.fillRoundRect(x - 7, y - 7, width + 14, height + 14, 110, 110);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setPaint(new TexturePaint(screen, new Rectangle(x, y, width, height)));
        g.fill(new RoundRectangle2D.Float(x, y, width, height, 96, 96));
    }
}
