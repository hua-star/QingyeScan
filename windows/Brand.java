import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

// Render the paths in Android's res/drawable/logo.xml at desktop and home-screen sizes.
class Brand {
  public static void main(String[] args) throws Exception {
    for (int n : new int[] {16, 32, 48, 64, 128, 180, 192, 256, 512, 1024}) {
      BufferedImage b = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = b.createGraphics();
      g.scale(n / 96., n / 96.);
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      Color green = new Color(0x006955);
      g.setColor(green);
      g.fillRoundRect(2, 2, 92, 92, 40, 40);
      Path2D p = new Path2D.Float();
      p.moveTo(30, 20);
      p.lineTo(55, 20);
      p.lineTo(70, 35);
      p.lineTo(70, 70);
      p.quadTo(70, 76, 64, 76);
      p.lineTo(30, 76);
      p.quadTo(25, 76, 25, 70);
      p.lineTo(25, 26);
      p.quadTo(25, 20, 30, 20);
      g.setColor(Color.WHITE);
      g.fill(p);
      g.setColor(new Color(0x8BDFB8));
      g.fillPolygon(new int[] {55, 55, 70}, new int[] {20, 35, 35}, 3);
      g.setStroke(new BasicStroke(4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(green);
      g.drawLine(36, 40, 49, 40);
      g.drawLine(36, 61, 55, 61);
      g.setStroke(new BasicStroke(6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(new Color(0xAFF990));
      g.drawLine(16, 50, 80, 50);
      g.dispose();
      ImageIO.write(b, "png", new File(args[0], n + ".png"));
    }
  }
}
