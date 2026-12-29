package com.osrsplan.sync;

import java.util.function.IntUnaryOperator;

/** How one account fact is read. Null means unknown, and an unknown fact is never sent, least of all as 0. */
final class FactEvidence
{
	/** What a value of 0 proves. */
	enum Zero
	{
		/** The game always sends this value, so 0 is 0. */
		ALWAYS,
		/** 0 counts only while the player variable that holds the value is not 0 itself. */
		BASE,
		/** The game may leave this value out, so 0 is unknown. */
		SENT
	}

	private enum Source
	{
		COMBAT_LEVEL, VARP, VARBIT
	}

	private enum Form
	{
		NUMBER, FROM, IS, BIT
	}

	final int id;
	final int variable;
	final Zero zero;
	private final Source source;
	private final Form form;
	private final int base, extra, limit;

	private FactEvidence(int id, Source source, int variable, int base, int extra, Zero zero, Form form, int limit)
	{
		if (id < 1 || limit < 0 || variable < 0 || (form == Form.BIT && limit >= Integer.SIZE))
		{
			throw new IllegalArgumentException("Invalid fact");
		}
		this.id = id;
		this.source = source;
		this.variable = variable;
		this.base = base;
		this.extra = extra;
		this.zero = zero;
		this.form = form;
		this.limit = limit;
	}

	private static FactEvidence varp(int id, int varp, Zero zero, Form form, int limit)
	{
		return new FactEvidence(id, Source.VARP, varp, varp, -1, zero, form, limit);
	}

	private static FactEvidence varbit(int id, int varbit, int base, Zero zero, Form form, int limit)
	{
		return new FactEvidence(id, Source.VARBIT, varbit, base, -1, zero, form, limit);
	}

	static FactEvidence combatLevel(int id, int max)
	{
		return new FactEvidence(id, Source.COMBAT_LEVEL, 0, 0, -1, Zero.SENT, Form.NUMBER, max);
	}

	static FactEvidence number(int id, int varp, Zero zero, int max)
	{
		return varp(id, varp, zero, Form.NUMBER, max);
	}
	static FactEvidence from(int id, int varp, Zero zero, int least)
	{
		return varp(id, varp, zero, Form.FROM, least);
	}
	static FactEvidence bit(int id, int varp, Zero zero, int index)
	{
		return varp(id, varp, zero, Form.BIT, index);
	}

	static FactEvidence numberBits(int id, int varbit, int base, Zero zero, int max)
	{
		return varbit(id, varbit, base, zero, Form.NUMBER, max);
	}
	static FactEvidence flagBits(int id, int varbit, int base, Zero zero)
	{
		return varbit(id, varbit, base, zero, Form.NUMBER, 1);
	}
	static FactEvidence isBits(int id, int varbit, int base, Zero zero, int value)
	{
		return varbit(id, varbit, base, zero, Form.IS, value);
	}
	static FactEvidence fromBits(int id, int varbit, int base, Zero zero, int least)
	{
		return varbit(id, varbit, base, zero, Form.FROM, least);
	}

	/** The game keeps a value above 511 in two parts. */
	static FactEvidence sumBits(int id, int varbit, int base, Zero zero, int extra, int max)
	{
		return new FactEvidence(id, Source.VARBIT, varbit, base, extra, zero, Form.NUMBER, max);
	}

	Integer read(int combatLevel, IntUnaryOperator varbits, IntUnaryOperator varps)
	{
		int value;
		try
		{
			if (source == Source.COMBAT_LEVEL)
			{
				value = combatLevel;
			}
			else
			{
				value = (source == Source.VARP ? varps : varbits).applyAsInt(variable);
			}
			if (extra >= 0)
			{
				value += 512 * varbits.applyAsInt(extra);
			}
			if (value == 0 && (zero == Zero.SENT || (zero == Zero.BASE && varps.applyAsInt(base) == 0)))
			{
				return null;
			}
		}
		catch (RuntimeException unavailable)
		{
			return null;
		}
		// Every 32-bit word is a valid set of bits, including a negative one.
		if (form == Form.BIT)
		{
			return value >>> limit & 1;
		}
		if (value < 0)
		{
			return null;
		}
		if (form == Form.FROM)
		{
			return value >= limit ? 1 : 0;
		}
		if (form == Form.IS)
		{
			return value == limit ? 1 : 0;
		}
		return value <= limit ? value : null;
	}
}
