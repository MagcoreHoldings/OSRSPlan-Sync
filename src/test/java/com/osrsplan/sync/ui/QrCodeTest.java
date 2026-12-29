package com.osrsplan.sync.ui;

import java.awt.image.BufferedImage;
import java.security.MessageDigest;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class QrCodeTest
{
	private static final String LINK = "https://osrsplan.com/connect/runelite#ABCD-EFGH";
	private static final int[] FORMAT = {0x77c4, 0x72f3, 0x7daa, 0x789d, 0x662f, 0x6318, 0x6c41, 0x6976};

	@Test
	public void exactByteAndReedSolomonWords()
	{
		assertArrayEquals(new int[]{66,246,135,71,71,7,51,162,242,246,247,55,39,55,6,198,22,226,230,54,246,210,
			246,54,246,230,230,86,55,66,247,39,86,230,86,198,151,70,82,52,20,36,52,66,212,84,100,116,128,236,17,236,
			17,236,17,226,127,182,2,224,206,30,253,138,246,235,183,81,9,212}, QrCode.codewords(LINK, 3));
	}

	private static int module(BufferedImage image, int x, int y, int scale)
	{
		return (image.getRGB((x + 4) * scale, (y + 4) * scale) & 255) == 0 ? 1 : 0;
	}

	@Test
	public void finderTimingQuietZoneAndFormat()
	{
		BufferedImage image = new QrCode(LINK).image();
		assertEquals(185, image.getWidth());
		assertEquals(185, image.getHeight());
		for (int y = -4; y < 33; y++)
		{
			for (int x = -4; x < 33; x++)
			{
				if (x < 0 || y < 0 || x >= 29 || y >= 29)
				{
					assertEquals(0, module(image, x, y, 5));
				}
			}
		}
		for (int[] corner : new int[][]{{0,0}, {22,0}, {0,22}})
		{
			String[] rows = {"1111111", "1000001", "1011101", "1011101", "1011101", "1000001", "1111111"};
			for (int y = 0; y < 7; y++)
			{
				for (int x = 0; x < 7; x++)
				{
					assertEquals(rows[y].charAt(x) - '0', module(image, x + corner[0], y + corner[1], 5));
				}
			}
		}
		for (int i = 8; i <= 20; i++)
		{
			assertEquals(1 - i % 2, module(image, 6, i, 5));
			assertEquals(1 - i % 2, module(image, i, 6, 5));
		}
		formatMask(image, 29, 5);
	}

	private static int formatMask(BufferedImage image, int size, int scale)
	{
		int bits = 0;
		for (int i = size - 1; i >= size - 7; i--)
		{
			bits = bits * 2 + module(image, 8, i, scale);
		}
		for (int i = size - 8; i < size; i++)
		{
			bits = bits * 2 + module(image, i, 8, scale);
		}
		for (int i = 0; i < FORMAT.length; i++)
		{
			if (bits == FORMAT[i])
			{
				return i;
			}
		}
		throw new AssertionError("Unexpected format");
	}

	@Test
	public void completeMatricesMatchIndependentByteModeVectors() throws Exception
	{
		String[] vectors = {
			"ac910454 9e94f4e7 9723c670 80041b6b 22767a6c 446cda87 88a797f2 275322f6",
			"d205e368 a70be1df 4ddb3cc0 a8907956 46ad7c63 4c1d9225 d97ca620 2900acc0",
			"f191f171 093f0ff6 c1642ce1 1f2b72aa e966dce0 c6640e3a c9381b9a cbc4505d",
			"5ea652eb d5156ebf 78c9264d 0b75a2c4 b4f766aa a9bcc156 806afdff a17f800b",
			"566b723f b052b8ee a66c634b 80da08f5 c02dcd54 6936c3fd 8b8267eb 934eb5ef",
			"a88bbefb dcb138e8 30369efb 750212ee 9f467b8e b21682fd 54552ba6 f9275303",
			"12ffebf6 0fd69d9c 0ec4af00 caafc299 09da375b ac4830b1 c2de1d24 5242ed9b",
			"861fe234 fc51665c de5adbfd 6ef7497a 62d3b851 c69bd0fa 208377f6 35bbc0dc",
			"a1472257 a0cd4154 4f941574 6da3be6d 223a0154 d3c40300 bdc74cb6 7a85bcd4",
			"f0037b9e e27a5493 61304231 c3ca6bd7 50726912 08b0e22f 0f08666a 1af4000c"};
		int[] lengths = {1, 18, 47, 54, 79, 107, 135, 155, 193, 231};
		for (int i = 0; i < lengths.length; i++)
		{
			BufferedImage image = new QrCode(i == 2 ? LINK : "x".repeat(lengths[i])).image();
			int size = 21 + i * 4, scale = 196 / (size + 8);
			assertEquals(scale * (size + 8), image.getHeight());
			int mask = formatMask(image, size, scale);
			MessageDigest sha = MessageDigest.getInstance("SHA-256");
			for (int y = 0; y < size; y++)
			{
				for (int x = 0; x < size; x++)
				{
					sha.update((byte)module(image, x, y, scale));
				}
			}
			StringBuilder hex = new StringBuilder();
			for (byte b : Arrays.copyOf(sha.digest(), 4))
			{
				hex.append(String.format("%02x", b));
			}
			assertEquals("Version " + (i + 1), vectors[i].split(" ")[mask], hex.toString());
		}
	}

	@Test(expected = IllegalArgumentException.class)
	public void rejectsOversize()
	{
		new QrCode("x".repeat(272));
	}
}
