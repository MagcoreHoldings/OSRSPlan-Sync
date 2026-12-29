package com.osrsplan.sync.ui;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** QR Model 2, ASCII byte mode, level L, versions 1 through 10. */
public final class QrCode
{
	private static final int[] DATA = {0, 19, 34, 55, 80, 108, 136, 156, 194, 232, 274};
	private static final int[] BLOCKS = {0, 1, 1, 1, 1, 1, 2, 2, 2, 2, 4};
	private static final int[] PARITY = {0, 7, 10, 15, 20, 26, 18, 20, 24, 30, 18};
	private final int version, size;
	private final boolean[][] fixed;
	private final boolean[][] modules;

	public QrCode(String text)
	{
		if (!StandardCharsets.US_ASCII.newEncoder().canEncode(text))
		{
			throw new IllegalArgumentException();
		}
		int v = 1;
		while (v <= 10 && text.length() + (v == 10 ? 3 : 2) > DATA[v])
		{
			v++;
		}
		if (v > 10)
		{
			throw new IllegalArgumentException();
		}
		version = v;
		size = 17 + 4 * version;
		fixed = new boolean[size][size];
		modules = new boolean[size][size];
		patterns();
		int[] words = codewords(text, version);
		int best = Integer.MAX_VALUE;
		int choice = 0;
		for (int mask = 0; mask < 8; mask++)
		{
			place(words, mask);
			int score = penalty();
			if (score < best)
			{
				best = score;
				choice = mask;
			}
		}
		place(words, choice);
	}

	static int[] codewords(String text, int v)
	{
		int[] data = new int[DATA[v]];
		int p = v == 10 ? 2 : 1;
		data[0] = 0x40 | (text.length() >> (v == 10 ? 12 : 4));
		if (v == 10)
		{
			data[1] = (text.length() >> 4) & 255;
		}
		data[p] = (text.length() & 15) << 4;
		for (int i = 0; i < text.length(); i++)
		{
			int value = text.charAt(i);
			data[p] |= value >> 4;
			data[++p] = (value & 15) << 4;
		}
		int pad = 236;
		while (++p < data.length)
		{
			data[p] = pad;
			pad ^= 236 ^ 17;
		}

		int count = BLOCKS[v], parity = PARITY[v], shortest = data.length / count;
		int[] result = new int[data.length + count * parity];
		int offset = 0, extra = shortest * count;
		for (int b = 0; b < count; b++)
		{
			int length = shortest + (b >= count - data.length % count ? 1 : 0);
			int[] block = Arrays.copyOfRange(data, offset, offset + length);
			offset += length;
			for (int j = 0; j < shortest; j++)
			{
				result[j * count + b] = block[j];
			}
			if (length > shortest)
			{
				result[extra++] = block[shortest];
			}
			int[] check = remainder(block, parity);
			for (int j = 0; j < parity; j++)
			{
				result[data.length + j * count + b] = check[j];
			}
		}
		return result;
	}

	private static int multiply(int a, int b)
	{
		int product = 0;
		while (b != 0)
		{
			if ((b & 1) != 0)
			{
				product ^= a;
			}
			b >>= 1;
			a <<= 1;
			if (a >= 256)
			{
				a ^= 0x11d;
			}
		}
		return product;
	}

	private static int[] remainder(int[] data, int degree)
	{
		int[] divisor = new int[degree + 1];
		divisor[0] = 1;
		int root = 1;
		for (int i = 1; i <= degree; i++)
		{
			for (int j = i; j > 0; j--)
			{
				divisor[j] ^= multiply(divisor[j - 1], root);
			}
			root = multiply(root, 2);
		}
		int[] work = Arrays.copyOf(data, data.length + degree);
		for (int i = 0; i < data.length; i++)
		{
			int lead = work[i];
			for (int j = 1; j <= degree; j++)
			{
				work[i + j] ^= multiply(lead, divisor[j]);
			}
		}
		return Arrays.copyOfRange(work, data.length, work.length);
	}

	private void set(int x, int y, boolean dark)
	{
		if (x < 0 || y < 0 || x >= size || y >= size)
		{
			return;
		}
		fixed[y][x] = true;
		modules[y][x] = dark;
	}

	private void square(int x, int y, int radius)
	{
		for (int i = -radius; i <= radius; i++)
		{
			for (int j = -radius; j <= radius; j++)
			{
				int d = Math.max(Math.abs(i), Math.abs(j));
				set(x + i, y + j, radius == 4 ? d == 3 || d <= 1 : d != 1);
			}
		}
	}

	private static int bch(int value, int degree, int generator)
	{
		int check = value << degree;
		for (int i = 17; i >= degree; i--)
		{
			if ((check & (1 << i)) != 0)
			{
				check ^= generator << (i - degree);
			}
		}
		return (value << degree) | check;
	}

	private void patterns()
	{
		for (int i = 0; i < size; i++)
		{
			set(6, i, i % 2 == 0);
			set(i, 6, i % 2 == 0);
		}
		square(3, 3, 4);
		square(size - 4, 3, 4);
		square(3, size - 4, 4);
		if (version == 1)
		{
			return;
		}
		int last = size - 7;
		int[] centers = version < 7 ? new int[]{6, last} : new int[]{6, (last + 6) / 2, last};
		for (int x : centers)
		{
			for (int y : centers)
			{
				if ((x == 6 && (y == 6 || y == last)) || (x == last && y == 6))
				{
					continue;
				}
				square(x, y, 2);
			}
		}
		if (version >= 7)
		{
			int bits = bch(version, 12, 0x1f25);
			for (int i = 0; i < 18; i++)
			{
				int a = size - 11 + i % 3, b = i / 3;
				set(a, b, (bits & (1 << i)) != 0);
				set(b, a, (bits & (1 << i)) != 0);
			}
		}
	}

	private void format(int mask)
	{
		int bits = bch(8 | mask, 10, 0x537) ^ 0x5412;
		for (int i = 0; i < 15; i++)
		{
			boolean on = (bits & (1 << i)) != 0;
			if (i <= 7)
			{
				set(8, i < 6 ? i : i + 1, on);
			}
			else
			{
				set(i == 8 ? 7 : 14 - i, 8, on);
			}
			if (i < 8)
			{
				set(size - 1 - i, 8, on);
			}
			else
			{
				set(8, size - 15 + i, on);
			}
		}
		set(8, size - 8, true);
	}

	private static boolean flip(int mask, int x, int y)
	{
		int product = x * y;
		switch (mask)
		{
			case 0:
				return (x + y) % 2 == 0;
			case 1:
				return y % 2 == 0;
			case 2:
				return x % 3 == 0;
			case 3:
				return (x + y) % 3 == 0;
			case 4:
				return (y / 2 + x / 3) % 2 == 0;
			case 5:
				return product % 2 + product % 3 == 0;
			case 6:
				return (product % 2 + product % 3) % 2 == 0;
			default:
				return ((x + y) % 2 + product % 3) % 2 == 0;
		}
	}

	private void place(int[] words, int mask)
	{
		format(mask);
		int index = 0;
		boolean up = true;
		for (int right = size - 1; right > 0; right -= 2)
		{
			if (right == 6)
			{
				right--;
			}
			for (int i = 0; i < size; i++)
			{
				int y = up ? size - 1 - i : i;
				for (int x = right; x >= right - 1; x--)
				{
					if (fixed[y][x])
					{
						continue;
					}
					boolean bit = index < words.length * 8 && (words[index / 8] & (128 >> (index % 8))) != 0;
					modules[y][x] = bit ^ flip(mask, x, y);
					index++;
				}
			}
			up = !up;
		}
	}

	private int penalty()
	{
		int score = 0, dark = 0;
		for (int i = 0; i < size; i++)
		{
			for (int axis = 0; axis < 2; axis++)
			{
				int run = 0, window = 0;
				for (int j = 0; j < size; j++)
				{
					boolean bit = axis == 0 ? modules[i][j] : modules[j][i];
					run = bit == ((window & 1) != 0) ? run + 1 : 1;
					if (run >= 5)
					{
						score += run == 5 ? 3 : 1;
					}
					window = ((window << 1) | (bit ? 1 : 0)) & 2047;
					if (j >= 10 && (window == 0x5d0 || window == 0x05d))
					{
						score += 40;
					}
					if (axis != 0)
					{
						continue;
					}
					if (bit)
					{
						dark++;
					}
					if (i > 0 && j > 0 && modules[i - 1][j] == bit && modules[i][j - 1] == bit
						&& modules[i - 1][j - 1] == bit)
					{
						score += 3;
					}
				}
			}
		}
		return score + 10 * (Math.abs(20 * dark - 10 * size * size) / (size * size));
	}

	public BufferedImage image()
	{
		int scale = 196 / (size + 8);
		int side = scale * (size + 8);
		BufferedImage image = new BufferedImage(side, side, BufferedImage.TYPE_BYTE_BINARY);
		for (int y = 0; y < side; y++)
		{
			for (int x = 0; x < side; x++)
			{
				int row = y / scale - 4, column = x / scale - 4;
				boolean dark = row >= 0 && column >= 0 && row < size && column < size && modules[row][column];
				image.setRGB(x, y, dark ? 0 : 0xffffff);
			}
		}
		return image;
	}
}
