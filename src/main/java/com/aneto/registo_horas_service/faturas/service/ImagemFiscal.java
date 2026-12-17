package com.aneto.registo_horas_service.faturas.service;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class ImagemFiscal {
    private ImagemFiscal() {}

    static int orientacaoExif(byte[] bytes) {
        if (bytes.length < 4 || u(bytes, 0) != 0xff || u(bytes, 1) != 0xd8) return 1;
        int pos = 2;
        while (pos + 4 <= bytes.length && u(bytes, pos++) == 0xff) {
            int marcador = u(bytes, pos++);
            if (marcador == 0xff) {
                pos--;
                continue;
            }
            if (marcador == 0xda || marcador == 0xd9) break;
            int tamanho = u(bytes, pos) * 256 + u(bytes, pos + 1);
            if (tamanho < 2 || tamanho > bytes.length - pos) break;
            if (marcador == 0xe1 && tamanho >= 16 && bytes[pos + 2] == 'E' && bytes[pos + 3] == 'x'
                    && bytes[pos + 4] == 'i' && bytes[pos + 5] == 'f' && bytes[pos + 6] == 0 && bytes[pos + 7] == 0) {
                return lerOrientacao(ByteBuffer.wrap(bytes, pos + 8, tamanho - 8).slice());
            }
            pos += tamanho;
        }
        return 1;
    }

    private static int lerOrientacao(ByteBuffer tiff) {
        int ordem = Short.toUnsignedInt(tiff.getShort(0));
        if (ordem == 0x4949) tiff.order(ByteOrder.LITTLE_ENDIAN);
        else if (ordem != 0x4d4d) return 1;
        if (tiff.getShort(2) != 42) return 1;
        int tabela = tiff.getInt(4);
        if (tabela < 8 || tabela > tiff.limit() - 2) return 1;
        int entradas = Math.min(Short.toUnsignedInt(tiff.getShort(tabela)), (tiff.limit() - tabela - 2) / 12);
        for (int i = 0; i < entradas; i++) {
            int entrada = tabela + 2 + i * 12;
            if (Short.toUnsignedInt(tiff.getShort(entrada)) == 0x0112 && tiff.getShort(entrada + 2) == 3
                    && tiff.getInt(entrada + 4) == 1) {
                int orientacao = Short.toUnsignedInt(tiff.getShort(entrada + 8));
                return orientacao >= 1 && orientacao <= 8 ? orientacao : 1;
            }
        }
        return 1;
    }

    private static int u(byte[] bytes, int pos) { return Byte.toUnsignedInt(bytes[pos]); }

    static BufferedImage orientar(BufferedImage imagem, int orientacao) {
        if (orientacao == 1) return imagem;
        int w = imagem.getWidth();
        int h = imagem.getHeight();
        var transformacao = switch (orientacao) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, h, w);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);
            default -> throw new IllegalArgumentException("Orientação EXIF inválida.");
        };
        var saida = new BufferedImage(orientacao >= 5 ? h : w, orientacao >= 5 ? w : h, BufferedImage.TYPE_INT_RGB);
        Graphics2D desenho = saida.createGraphics();
        try {
            desenho.drawImage(imagem, transformacao, null);
        } finally {
            desenho.dispose();
        }
        return saida;
    }

    static BufferedImage reduzir(BufferedImage imagem, int lado) {
        var escala = Math.min(1.0, lado / (double) Math.max(imagem.getWidth(), imagem.getHeight()));
        if (escala == 1.0) return imagem;
        int w = Math.max(1, (int) Math.round(imagem.getWidth() * escala));
        int h = Math.max(1, (int) Math.round(imagem.getHeight() * escala));
        var saida = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        var desenho = saida.createGraphics();
        try {
            desenho.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            desenho.drawImage(imagem, 0, 0, w, h, null);
        } finally {
            desenho.dispose();
        }
        return saida;
    }

    static BufferedImage melhorar(BufferedImage imagem) {
        int w = imagem.getWidth();
        int h = imagem.getHeight();
        var claro = new int[w * h];
        var histograma = new int[256];
        for (int y = 0; y < h; y++) {
            imagem.getRGB(0, y, w, 1, claro, y * w, w);
            for (int i = y * w; i < (y + 1) * w; i++) {
                int rgb = claro[i];
                int nivel = (77 * ((rgb >> 16) & 255) + 150 * ((rgb >> 8) & 255) + 29 * (rgb & 255)) >> 8;
                claro[i] = nivel;
                histograma[nivel]++;
            }
        }
        int limite = claro.length / 1000;
        int baixo = 0;
        int alto = 255;
        for (int n = 0; baixo < alto && n + histograma[baixo] <= limite; n += histograma[baixo++]) { }
        for (int n = 0; alto > baixo && n + histograma[alto] <= limite; n += histograma[alto--]) { }
        var saida = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        var amostras = saida.getRaster();
        int[] linha = new int[w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                int nivel = claro[i];
                if (x > 0 && x < w - 1 && y > 0 && y < h - 1) {
                    nivel += (4 * nivel - claro[i - 1] - claro[i + 1] - claro[i - w] - claro[i + w]) / 8;
                }
                linha[x] = alto - baixo < 5 ? limitar(nivel) : limitar(255 * (nivel - baixo) / (alto - baixo));
            }
            amostras.setSamples(0, y, w, 1, 0, linha);
        }
        return saida;
    }

    private static int limitar(int nivel) { return Math.max(0, Math.min(255, nivel)); }
}
