package com.kaiserdev.geminitrigger;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

public final class StudioTest {
    private static void require(boolean value,String what) {
        if (!value) throw new AssertionError(what);
    }

    private static NodeList items(Path path) throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(path.toFile()).getElementsByTagName("item");
    }

    public static void main(String[] args) throws Exception {
        Set<String> recipes = new HashSet<>();
        for (int scene=0;scene<StudioStyle.SCENES.length;scene++) {
            for (int palette=0;palette<StudioStyle.NAMES.length;palette++) {
                StudioStyle s = StudioStyle.DEFAULT.scene(scene).palette(palette);
                for (int i=0;i<32;i++) {
                    require(s.equals(StudioStyle.read(s.key())),"Broken recipe");
                    require(recipes.add(s.key()),"Repeated variation");
                    s = s.reshuffle();
                }
            }
        }
        for (String invalid : new String[]{null,"","-4-1-3","1-5-100000","0-0-x","4-0-0","0-6-3","03-2-2"}) {
            require(StudioStyle.read(invalid) == null,"Invalid recipe accepted");
        }
        require(StudioStyle.favorites("0-2-4,9-0-1,0-2-4").size() == 1,"Duplicate favorites");
        require(StudioStyle.favorites(String.join(",",recipes)).size() == StudioStyle.MAX_FAVORITES,"Limit");
        Path res = Paths.get("app/res");
        Path dir = res.resolve("drawable-nodpi");
        Path map = res.resolve("xml/appfilter.xml");
        require(Arrays.equals(Files.readAllBytes(map),Files.readAllBytes(Paths.get("app/assets/appfilter.xml"))),"Pack metadata");
        NodeList icons = items(res.resolve("xml/drawable.xml"));
        Set<String> ids = new HashSet<>(), used = new HashSet<>(), components = new HashSet<>();
        for (int i=0;i<icons.getLength();i++) {
            String id = ((Element)icons.item(i)).getAttribute("drawable");
            require(ids.add(id),"Duplicate icon");
            require(Files.size(dir.resolve(id+".png"))>0,"Icon");
            require(Files.size(dir.resolve(id.replace("aurora_","glyph_")+".png"))>0,"Mask");
        }
        NodeList mappings = items(map);
        for (int i=0;i<mappings.getLength();i++) {
            Element item = (Element)mappings.item(i);
            String component = item.getAttribute("component");
            require(components.add(component) && component.startsWith("ComponentInfo{") && component.endsWith("}"),component);
            used.add(item.getAttribute("drawable"));
        }
        require(ids.equals(used) && ids.size() == 22,"Pack coverage");
        OriginOsDebloatEngine.AuditReport audit=new OriginOsDebloatEngine.AuditReport();
        audit.allDisabledKnown.add("example.external");
        require(audit.getTotalUndoAvailable()==0,"External disable included in undo");
        audit.storedUndoCount=2;
        require(audit.getTotalUndoAvailable()==2,"Recorded history");
        Path pack = Paths.get("server_kaistudio/dl/Aurora160-v3-fca987b1aff9.apk");
        if(Files.exists(pack)) {
            require(Files.size(pack)==9679079,"Optional APK size");
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(pack));
            require(String.format("%064x",new java.math.BigInteger(1,digest)).equals(
                    "fca987b1aff9f88534fcf0a02818d1a20bdd9c7b8562c9d139dec6ed229f4836"),"Optional APK checksum");
            try (java.util.zip.ZipFile zip=new java.util.zip.ZipFile(pack.toFile())) {
                require(zip.getEntry("assets/Lucide-LICENSE.txt")!=null,"Missing notices");
                try(InputStream notices=zip.getInputStream(zip.getEntry("assets/Lucide-LICENSE.txt"))) {
                    String text=new String(notices.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
                    require(text.contains("Lucide Contributors 2022") && text.contains("The MIT License")
                            && text.contains("Cole Bemis"),"Incomplete Lucide/Feather notices");
                }
                require(zip.stream().filter(e -> e.getName().matches("res/drawable[^/]*/aurora_.*[.]png")).count()==160,"160 icons");
                require(zip.stream().filter(e -> e.getName().matches("res/drawable[^/]*/glyph_.*[.]png")).count()==160,"160 glyphs");
                System.out.println("PASS remote pack, 160 faces, 160 masks, notices");
            }
        }
        Path glass=Paths.get("server_kaistudio/dl/Lumi160-v1-a62c27fade53.apk");
        if(Files.exists(glass)) {
            require(Files.size(glass)==10240233,"Glass size");
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(glass));
            require(String.format("%064x",new java.math.BigInteger(1,digest)).equals(
                    "a62c27fade5397a527f3eda41cb7017970a115fd5d33d5103f3f0a9e69c85c9d"),"Glass digest");
            try(java.util.zip.ZipFile zip=new java.util.zip.ZipFile(glass.toFile())) {
                require(zip.getEntry("assets/Lucide-LICENSE.txt")!=null,"Missing notices");
                Set<String> images=new HashSet<>();
                for(java.util.zip.ZipEntry item:Collections.list(zip.entries())) {
                    if(!item.getName().matches("res/drawable[^/]*/aurora_.*[.]png")) continue;
                    try(InputStream input=zip.getInputStream(item)) {
                        java.awt.image.BufferedImage face=javax.imageio.ImageIO.read(input);
                        int alpha=face.getRGB(40,128)>>>24;
                        require(alpha>0 && alpha<255,"Missing translucent lens");
                        require((face.getRGB(0,0)>>>24)==0,"Opaque corners");
                        require(images.add(item.getName()),"Duplicate name");
                    }
                }
                require(images.size()==160,"Glass icon count");
                System.out.println("PASS Lumi Glass 160, alpha, digest, notices");
            }
        }
        File file = File.createTempFile("kai-preview-",".font");
        try {
            try (InputStream own=Files.newInputStream(res.resolve("font/kai_01.ttf"))) { FontFile.copy(own,file); }
            try (InputStream valid = Files.newInputStream(res.resolve("font/manrope_regular.ttf"))) {
                FontFile.copy(valid,file);
            }
            try (InputStream invalid = Files.newInputStream(dir.resolve("aurora_music.png"))) {
                FontFile.copy(invalid,file);
                throw new AssertionError("PNG accepted as TTF");
            } catch (IOException expected) {}
        } finally { Files.deleteIfExists(file.toPath()); }
        System.out.println("PASS "+recipes.size()+" recipes, favorites, "+ids.size()+" icons, "+components.size()+" mappings, font checks");
    }
}
