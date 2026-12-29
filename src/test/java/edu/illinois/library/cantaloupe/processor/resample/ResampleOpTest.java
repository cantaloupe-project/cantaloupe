package edu.illinois.library.cantaloupe.processor.resample;

import org.junit.jupiter.api.Test;

import java.awt.Transparency;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;

import static org.junit.jupiter.api.Assertions.*;

class ResampleOpTest {

    private static BufferedImage profiledImage(boolean alpha) {
        // Use a real non-sRGB profile without an external test fixture.
        var space = new ICC_ColorSpace(ICC_Profile.getInstance(ColorSpace.CS_LINEAR_RGB));
        var model = new ComponentColorModel(space, alpha, false,
                alpha ? Transparency.TRANSLUCENT : Transparency.OPAQUE,
                DataBuffer.TYPE_BYTE);
        var raster = model.createCompatibleWritableRaster(16, 12);
        int[] sample = alpha ? new int[] { 90, 50, 25, 160 } : new int[] { 90, 50, 25 };
        for (int y = 0; y < raster.getHeight(); y++) {
            for (int x = 0; x < raster.getWidth(); x++) {
                raster.setPixel(x, y, sample);
            }
        }
        return new BufferedImage(model, raster, false, null);
    }

    @Test
    void preservesProfileAndSamplesWhenDownscaling() {
        BufferedImage source = profiledImage(false);
        BufferedImage result = new ResampleOp(9, 7, false).filter(source, null);

        assertArrayEquals(source.getRaster().getPixel(0, 0, (int[]) null),
                result.getRaster().getPixel(4, 3, (int[]) null));
        assertEquals(source.getRGB(0, 0), result.getRGB(4, 3));
        assertSame(source.getColorModel().getColorSpace(),
                result.getColorModel().getColorSpace());
    }

    @Test
    void preservesProfileAndAlphaWhenUpscaling() {
        BufferedImage source = profiledImage(true);
        BufferedImage result = new ResampleOp(24, 18, false).filter(source, null);

        assertTrue(result.getColorModel().hasAlpha());
        assertEquals(source.getRGB(0, 0), result.getRGB(12, 9));
        assertEquals(160, result.getAlphaRaster().getSample(12, 9, 0));
    }

    @Test
    void respectsAnExplicitDestination() {
        BufferedImage destination = new BufferedImage(9, 7, BufferedImage.TYPE_3BYTE_BGR);
        assertSame(destination, new ResampleOp(9, 7, false)
                .filter(profiledImage(false), destination));
    }

    @Test
    void keepsStandardAndLinearOutputModes() {
        BufferedImage source = new BufferedImage(16, 12, BufferedImage.TYPE_INT_RGB);
        assertEquals(BufferedImage.TYPE_3BYTE_BGR,
                new ResampleOp(9, 7, false).filter(source, null).getType());
        assertSame(ColorSpace.getInstance(ColorSpace.CS_LINEAR_RGB),
                new ResampleOp(9, 7, true).filter(source, null).getColorModel().getColorSpace());
    }
}
