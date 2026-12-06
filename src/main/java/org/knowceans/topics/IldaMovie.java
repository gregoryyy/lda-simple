/*
 * (C) 2026, lda-simple revival of knowceans-ilda (Heinrich 2011). GPL v3.
 */
package org.knowceans.topics;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;

import org.knowceans.corpus.NumCorpus;
import org.knowceans.topics.simple.IldaGibbs;
import org.knowceans.util.CokusRandom;

/**
 * Visual convergence runs of {@link IldaGibbs} on the bars corpus (ROAD B2),
 * headless. Renders the topic–word distributions of all active topics as 5 ×
 * 5 images every few iterations into an animated GIF and the last frame into
 * a PNG. Topics are ordered by age (serial number), so a topic keeps its place
 * while it lives. A green frame marks a topic born in the Gibbs sweep since
 * the last frame, an orange frame one born by a split; the caption counts
 * births, deaths, splits and merges since the start. The true bars are shown
 * in the top row.
 *
 * <p>
 * Usage: {@code IldaMovie [iterations [every [splitMerge [seed [out]]]]]}; out
 * is the file base (default {@code eval/results/ilda-bars-gibbs} or
 * {@code -splitmerge}).
 */
public final class IldaMovie {

    static final int PIX = 7, TILE = 5 * PIX, GAP = 9, COLS = 12, ROWS = 6, TOP = 46;

    public static void main(String[] args) throws IOException {
        Locale.setDefault(Locale.US);
        System.setProperty("java.awt.headless", "true");
        int niter = args.length > 0 ? Integer.parseInt(args[0]) : 300;
        int every = args.length > 1 ? Integer.parseInt(args[1]) : 5;
        int sm = args.length > 2 ? Integer.parseInt(args[2]) : 0;
        long seed = args.length > 3 ? Long.parseLong(args[3]) : 1;
        String out = args.length > 4 ? args[4] : "eval/results/ilda-bars-" + (sm > 0 ? "splitmerge" : "gibbs");

        NumCorpus corpus = IldaRuns.corpus("bars", 0, 10);
        Random rand = new CokusRandom(seed);
        corpus.split(10, 0, rand);
        int[][] w = ((NumCorpus) corpus.getTrainCorpus()).getDocWords(rand);
        int[][] wq = ((NumCorpus) corpus.getTestCorpus()).getDocWords(rand);
        IldaGibbs g = new IldaGibbs(w, wq, 0, 25, 1, 0.1, 1.5, rand);
        g.splitMerge = sm;
        g.init();

        List<BufferedImage> frames = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        double[][] truth = IldaRuns.bars(10);
        String mode = sm > 0 ? "Gibbs + split-merge (" + sm + " / iteration)" : "Gibbs";
        frames.add(frame(g, truth, seen, 0, mode, Double.NaN));
        for (int it = 0; it < niter; it += every) {
            g.run(Math.min(every, niter - it));
            double ppx = Double.NaN;
            if (it + every >= niter || (it + every) % 50 == 0) {
                ppx = IldaRuns.ppx(g, 20);
            }
            frames.add(frame(g, truth, seen, Math.min(it + every, niter), mode, ppx));
        }
        writeGif(frames, new File(out + ".gif"), 150, 2000);
        ImageIO.write(frames.get(frames.size() - 1), "png", new File(out + ".png"));
        System.out.printf("%s: %d frames, K = %d, K1%% = %d, births %d, deaths %d, splits %d / %d, "
            + "merges %d / %d%n", out, frames.size(), g.getK(), IldaRuns.k1(g.getTopicCounts()), g.births,
            g.deaths, g.splitsAccepted, g.splitsProposed, g.mergesAccepted, g.mergesProposed);
    }

    static BufferedImage frame(IldaGibbs g, double[][] truth, Set<Integer> seen, int iter, String mode,
        double ppx) {
        int width = GAP + COLS * (TILE + GAP);
        int height = TOP + 2 * (TILE + GAP) + ROWS * (TILE + GAP) + 4;
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = img.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setColor(new Color(235, 235, 235));
        g2.fillRect(0, 0, width, height);
        g2.setColor(Color.black);
        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        int[] nk = g.getTopicCounts();
        int[] serial = g.getTopicSerials();
        double[][] phi = g.getPhi();
        double[] h = g.getHyper();
        g2.drawString(String.format("ILDA on 10 bars, %s, iteration %d", mode, iter), GAP, 16);
        g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        g2.drawString(String.format("K = %d, K1%% = %d, alpha = %.2f, beta = %.3f, gamma = %.2f%s", g.getK(),
            IldaRuns.k1(nk), h[0], h[1], h[2], Double.isNaN(ppx) ? "" : String.format(", perplexity %.2f", ppx)),
            GAP, 30);
        g2.drawString(String.format("births %d, deaths %d, splits %d, merges %d", g.births, g.deaths,
            g.splitsAccepted, g.mergesAccepted), GAP, 42);
        // true bars
        int y = TOP;
        g2.drawString("true", GAP + 10 * (TILE + GAP), y + TILE / 2 + 4);
        for (int k = 0; k < truth.length; k++) {
            tile(g2, truth[k], GAP + k * (TILE + GAP), y, null);
        }
        y += TILE + GAP + 4;
        g2.setColor(Color.gray);
        g2.drawLine(GAP, y - 6, width - GAP, y - 6);
        // topics by age
        Integer[] order = new Integer[nk.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> Integer.compare(serial[a], serial[b]));
        int W = java.util.Arrays.stream(nk).sum();
        int shown = 0;
        Map<Integer, Color> marks = new HashMap<>();
        for (int i : order) {
            if (!seen.contains(serial[i])) {
                marks.put(i, g.isSplitBorn(serial[i]) ? new Color(230, 120, 0) : new Color(0, 160, 0));
            }
        }
        for (int i : order) {
            if (shown >= COLS * (ROWS + 1)) break;
            int x = GAP + (shown % COLS) * (TILE + GAP), yy = y + (shown / COLS) * (TILE + GAP);
            tile(g2, phi[i], x, yy, iter > 0 ? marks.get(i) : null);
            // share of the tokens as a bar below the tile
            g2.setColor(new Color(60, 90, 160));
            g2.fillRect(x, yy + TILE + 2, (int) Math.ceil(TILE * Math.min(1, 10. * nk[i] / W)), 3);
            shown++;
        }
        if (nk.length > shown) {
            g2.setColor(Color.black);
            g2.drawString(String.format("+ %d more", nk.length - shown), width - 70, height - 6);
        }
        seen.clear();
        for (int s : serial) seen.add(s);
        g2.dispose();
        return img;
    }

    /** a topic as 5 x 5 grey values, normalised by its maximum */
    static void tile(Graphics2D g2, double[] p, int x, int y, Color mark) {
        double max = 0;
        for (double v : p) max = Math.max(max, v);
        for (int i = 0; i < 5; i++) {
            for (int j = 0; j < 5; j++) {
                float u = (float) (p[i * 5 + j] / max);
                g2.setColor(new Color(u, u, u));
                g2.fillRect(x + j * PIX, y + i * PIX, PIX, PIX);
            }
        }
        if (mark != null) {
            g2.setColor(mark);
            g2.setStroke(new BasicStroke(3));
            g2.drawRect(x - 2, y - 2, TILE + 3, TILE + 3);
            g2.setStroke(new BasicStroke(1));
        }
    }

    /** animated GIF, looping, with a longer pause on the last frame */
    static void writeGif(List<BufferedImage> frames, File file, int delayMs, int lastMs) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        file.delete();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(file)) {
            writer.setOutput(ios);
            writer.prepareWriteSequence(null);
            for (int f = 0; f < frames.size(); f++) {
                BufferedImage img = frames.get(f);
                ImageWriteParam param = writer.getDefaultWriteParam();
                IIOMetadata meta = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(img),
                    param);
                String fmt = meta.getNativeMetadataFormatName();
                IIOMetadataNode root = (IIOMetadataNode) meta.getAsTree(fmt);
                IIOMetadataNode gce = child(root, "GraphicControlExtension");
                gce.setAttribute("disposalMethod", "none");
                gce.setAttribute("userInputFlag", "FALSE");
                gce.setAttribute("transparentColorFlag", "FALSE");
                gce.setAttribute("delayTime", String.valueOf((f == frames.size() - 1 ? lastMs : delayMs) / 10));
                gce.setAttribute("transparentColorIndex", "0");
                if (f == 0) {
                    IIOMetadataNode apps = child(root, "ApplicationExtensions");
                    IIOMetadataNode app = new IIOMetadataNode("ApplicationExtension");
                    app.setAttribute("applicationID", "NETSCAPE");
                    app.setAttribute("authenticationCode", "2.0");
                    app.setUserObject(new byte[] {1, 0, 0});
                    apps.appendChild(app);
                }
                meta.setFromTree(fmt, root);
                writer.writeToSequence(new IIOImage(img, null, meta), param);
            }
            writer.endWriteSequence();
        }
    }

    static IIOMetadataNode child(IIOMetadataNode root, String name) {
        for (int i = 0; i < root.getLength(); i++) {
            if (root.item(i).getNodeName().equalsIgnoreCase(name)) return (IIOMetadataNode) root.item(i);
        }
        IIOMetadataNode node = new IIOMetadataNode(name);
        root.appendChild(node);
        return node;
    }
}
