package com.mathworksheet.review;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

import javax.imageio.ImageIO;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.split.Box;

/**
 * 그림 이미지 처리(설계서 9장): 원본 해상도에서 잘라내기, 인쇄 크기 기준 300dpi를 넘으면 줄이기, PNG로 저장.
 * 색·밝기·선은 손대지 않는다(흑백 정리·지우개는 5단계).
 */
public final class FigureImages {

    /**
     * 가장 넓게 인쇄될 때(1단 형식의 본문 너비 약 17cm)의 300dpi 너비. 이보다 큰 그림은 줄여 Word 파일 크기를 관리한다.
     * 2단 형식에서 100%(약 8.2cm)로 써도 이보다 작아지지 않는다.
     */
    static final int MAX_WIDTH_PX = (int) Math.round(17.0 / 2.54 * 300);

    private FigureImages() {
    }

    /** 사진에서 영역을 잘라 PNG로. 영역이 사진 밖으로 나간 부분은 잘라낸다 */
    public static byte[] crop(byte[] photo, Box box) {
        BufferedImage image = read(photo, "사진");
        int x = Math.max(0, box.x());
        int y = Math.max(0, box.y());
        int w = Math.min(image.getWidth(), box.right()) - x;
        int h = Math.min(image.getHeight(), box.bottom()) - y;
        if (w < 4 || h < 4) {
            throw ApiException.badRequest("그림 영역이 너무 작거나 사진 밖에 있습니다.");
        }
        return png(fit(copy(image.getSubimage(x, y, w, h))));
    }

    /** 올린 그림 파일(JPG·PNG)을 PNG로. 이미지가 아니면 거부한다 */
    public static byte[] normalize(byte[] file) {
        return png(fit(copy(read(file, "그림 파일"))));
    }

    public static BufferedImage fit(BufferedImage image) {
        if (image.getWidth() <= MAX_WIDTH_PX) {
            return image;
        }
        int h = (int) Math.round(image.getHeight() * (double) MAX_WIDTH_PX / image.getWidth());
        BufferedImage scaled = new BufferedImage(MAX_WIDTH_PX, Math.max(1, h), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scaled.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(image, 0, 0, scaled.getWidth(), scaled.getHeight(), null);
        g.dispose();
        return scaled;
    }

    /** 투명 배경은 흰색으로(인쇄용) */
    private static BufferedImage copy(BufferedImage source) {
        BufferedImage rgb = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
        g.drawImage(source, 0, 0, null);
        g.dispose();
        return rgb;
    }

    public static BufferedImage read(byte[] bytes, String what) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) {
                throw ApiException.badRequest(what + "을 읽을 수 없습니다. JPG나 PNG 파일인지 확인해 주세요.");
            }
            return image;
        } catch (IOException e) {
            throw ApiException.badRequest(what + "을 읽을 수 없습니다. JPG나 PNG 파일인지 확인해 주세요.");
        }
    }

    public static byte[] png(BufferedImage image) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
