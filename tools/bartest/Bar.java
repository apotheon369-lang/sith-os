package com.sith.os; import android.graphics.*; import java.util.*; import java.lang.reflect.*;
public class Bar {
 static void set(Object o, String n, Object v) throws Exception { Field f = TopBar.class.getDeclaredField(n); f.setAccessible(true); f.set(o, v); }
 static void one(java.awt.Graphics2D g, int y, String theme, String clock, String net, int bars, int wifi, int ch, boolean plug, boolean quiet, boolean buzz, boolean fly, int icons) throws Exception {
  android.content.Context c = new android.app.Activity(); new Store(c).put(Forge.THEME, theme); T.init(c); TopBar b = new TopBar(c); b.l = 0; b.t = 0; b.r = 1080; b.b = 123;
  b.clock = clock; b.net = net; b.bars = bars; b.wifi = wifi; b.charge = ch; b.plugged = plug; b.quiet = quiet; b.buzz = buzz; b.flying = fly; set(b, "holeL", 500); set(b, "holeR", 580);
  List<Bitmap> l = new ArrayList<>(); for (int i = 0; i < icons; i++) l.add(new Bitmap(i % 3)); set(b, "icons", l); b.arrange();
  java.awt.Graphics2D q = (java.awt.Graphics2D) g.create(0, y, 1080, 123); b.onDraw(new Canvas(q)); g.setColor(java.awt.Color.BLACK); g.fillOval(505, y + 12, 70, 70); g.fillRect(505, y, 70, 40); }
 public static void main(String[] a) throws Exception { java.awt.image.BufferedImage i = new java.awt.image.BufferedImage(1080, 1120, 1); java.awt.Graphics2D g = i.createGraphics(); g.setColor(new java.awt.Color(0x301018)); g.fillRect(0, 0, 1080, 1120); String r = Forge.THEMES[0].name;
  one(g, 0, r, "11:49", "5G", 2, -1, 96, false, false, false, false, 4); one(g, 140, r, "11:49", "5G+", 4, 3, 100, true, true, true, false, 8); one(g, 280, r, "23:58", "4G+", 3, 2, 24, false, true, false, false, 3); one(g, 420, r, "1:48", "", 0, -1, 10, false, false, false, false, 1); one(g, 560, r, "7:43", "", 0, 3, 58, true, false, false, true, 2);
  one(g, 700, Forge.THEMES[4].name, "11:49", "5G", 3, 3, 80, false, false, false, false, 4); one(g, 840, Forge.THEMES[9].name, "11:49", "5G", 3, 3, 80, false, false, false, false, 4); one(g, 980, Forge.THEMES[14].name, "11:49", "5G", 3, 3, 80, false, false, false, false, 4);
  javax.imageio.ImageIO.write(i, "png", new java.io.File(a[0])); } }
