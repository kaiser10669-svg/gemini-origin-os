import java.io.*;
import java.nio.file.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

// Serialize the RGBA buffer written by the compute shader, preserving transparency.
final class Encode {
    public static void main(String[] args) throws Exception {
        boolean lumi=Boolean.getBoolean("kai.lumi");
        Path out=Path.of(lumi?"build/lumi160":"build/aurora160");
        int index=0;
        try (InputStream stream=new BufferedInputStream(Files.newInputStream(out.resolve("faces.raw")))) {
            for(String line: Files.readAllLines(out.resolve("assets/aurora_index.txt"))) {
                String name=line.split("[|]")[0];
                BufferedImage img=new BufferedImage(256,256,BufferedImage.TYPE_INT_ARGB);
                for(int y=0;y<256;y++) for(int x=0;x<256;x++) {
                    int r=stream.read(),g=stream.read(),b=stream.read(),a=stream.read();
                    if(a<0) throw new EOFException();
                    img.setRGB(x,y,(a<<24)|(r<<16)|(g<<8)|b);
                }
                ImageIO.write(img,"png",out.resolve("res/drawable-nodpi/"+name+".png").toFile());
                if(lumi && index++<8) {
                    BufferedImage preview=new BufferedImage(88,88,BufferedImage.TYPE_INT_ARGB);
                    var g=preview.createGraphics();
                    g.drawImage(img.getScaledInstance(88,88,java.awt.Image.SCALE_AREA_AVERAGING),0,0,null);
                    g.dispose();
                    ImageIO.write(preview,"png",Path.of("app/res/drawable-nodpi/lumi_"+name.substring(7)+".png").toFile());
                }
            }
            if(stream.read()!=-1) throw new IOException("Unexpected tile count");
        }
    }
}
