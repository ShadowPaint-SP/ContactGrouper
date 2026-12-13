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
        new Panel("ringtone", 0x233876, 0xB6D7FF, "A ringtone for|every group", "Ein Klingelton|für jede Gruppe"),
        new Panel("groups", 0xB4E6D6, 0x125C51, "Your groups|at a glance", "Alle Gruppen|im Überblick"),
        new Panel("select", 0xE2D3FF, 0x58329B, "Add several|people at once", "Mehrere Kontakte|auf einmal"),
        new Panel("search", 0xFFD6C2, 0x973F24, "Find contacts|by group", "Kontakte nach|Gruppe finden")
    };

    public static void main(String[] args) throws Exception {
        var font = Font.createFont(Font.TRUETYPE_FONT, Path.of("scripts/play/assets/BricolageGrotesque-ExtraBold.ttf").toFile());
        for (String locale : new String[]{"en-US", "de-DE"}) {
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
            g.setColor(i == 1 ? accent : panel.scene.equals("ringtone") ? Color.WHITE : new Color(0x152039));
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
