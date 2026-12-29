package com.osrsplan.sync;

import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigInteger;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;

final class GeWire
{
	static final long MAX_TIME = 253402300799L;

	private GeWire()
	{
	}

	/** The offer as it goes on the wire, or null if it cannot be sent as it stands. */
	static JsonObject snapshot(int slot, GrandExchangeOffer offer)
	{
		JsonObject value = read(slot, offer);
		return isFinishing(value) ? null : value;
	}

	/**
	 * The game reports the last fill while the offer still says BUYING or SELLING, and BOUGHT or SOLD just after.
	 * Returns the offer in that short state, otherwise null. Never send it.
	 */
	static JsonObject finishing(int slot, GrandExchangeOffer offer)
	{
		JsonObject value = read(slot, offer);
		return isFinishing(value) ? value : null;
	}

	private static boolean isFinishing(JsonObject value)
	{
		if (value == null)
		{
			return false;
		}
		String state = value.get("state").getAsString();
		return (state.equals("BUYING") || state.equals("SELLING")) && value.get("filled").equals(value.get("total"));
	}

	/** Whether the offer is running and has bought or sold something. */
	static boolean filling(JsonObject offer)
	{
		String state = offer.get("state").getAsString();
		return (state.equals("BUYING") || state.equals("SELLING")) && !offer.get("filled").getAsString().equals("0");
	}

	/** Whether an offer can reach its last fill from the last known state: an empty slot or the same running offer. */
	static boolean canFinish(JsonObject before, JsonObject full)
	{
		return before.get("state").getAsString().equals("EMPTY")
			|| (before.get("state").equals(full.get("state")) && sameTerms(before, full));
	}

	/** Whether both describe one offer with the same fill. Coins and the finished state may still change. */
	static boolean sameFill(JsonObject full, JsonObject after)
	{
		return sameTerms(full, after) && full.get("filled").equals(after.get("filled")) && buying(full) == buying(after);
	}

	private static boolean sameTerms(JsonObject a, JsonObject b)
	{
		for (String key : new String[]{"itemId", "unitPrice", "total"})
		{
			if (!a.get(key).equals(b.get(key)))
			{
				return false;
			}
		}
		return true;
	}

	private static boolean buying(JsonObject offer)
	{
		String state = offer.get("state").getAsString();
		return state.equals("BUYING") || state.equals("BOUGHT") || state.equals("CANCELLED_BUY");
	}

	private static JsonObject read(int slot, GrandExchangeOffer offer)
	{
		if (slot < 0 || slot >= 8 || offer == null)
		{
			return null;
		}
		GrandExchangeOfferState state = offer.getState();
		if (state == null)
		{
			return null;
		}
		JsonObject value = new JsonObject();
		value.addProperty("slot", slot);
		value.addProperty("state", state.name());
		if (state == GrandExchangeOfferState.EMPTY)
		{
			return value;
		}
		int item = offer.getItemId(), total = offer.getTotalQuantity(), filled = offer.getQuantitySold();
		long price = offer.getPrice(), spent = offer.getSpent();
		if (item <= 0 || price <= 0 || price > 2149631130647L || total <= 0 || filled < 0
			|| filled > total || spent < 0 || (filled == 0 && spent != 0))
		{
			return null;
		}
		switch (state)
		{
			case BUYING:
			case SELLING:
				break;
			case BOUGHT:
			case SOLD:
				if (filled != total)
				{
					return null;
				}
				break;
			case CANCELLED_BUY:
			case CANCELLED_SELL:
				break;
			default:
				return null;
		}
		value.addProperty("itemId", Integer.toString(item));
		value.addProperty("unitPrice", Long.toString(price));
		value.addProperty("total", Integer.toString(total));
		value.addProperty("filled", Integer.toString(filled));
		value.addProperty("getSpent", Long.toString(spent));
		return value;
	}

	static JsonObject observation(long at, String marker, JsonObject offer)
	{
		JsonObject value = new JsonObject();
		value.addProperty("schema", 1);
		value.addProperty("observedAt", at);
		value.addProperty("marker", marker);
		if (offer != null)
		{
			value.add("offer", offer);
		}
		return value;
	}

	static final class Reply
	{
		final BigInteger sequence;
		final long receivedAt;
		final boolean reconcile;
		final String turn;
		/** Refused because another computer sent last. The sequence and turn say how this one can start again. */
		final boolean otherComputer;

		private Reply(BigInteger sequence, long receivedAt, boolean reconcile, String turn, boolean otherComputer)
		{
			this.sequence = sequence;
			this.receivedAt = receivedAt;
			this.reconcile = reconcile;
			this.turn = turn;
			this.otherComputer = otherComputer;
		}
	}

	private static final String DECIMAL = "[1-9][0-9]{0,18}";

	/** The refusal both uploads can get when another computer sent last, otherwise null. */
	static Reply otherComputer(int status, String body)
	{
		Reply reply = status == 409 ? parse(status, body) : null;
		return reply != null && reply.otherComputer ? reply : null;
	}

	static Reply parse(int status, String body)
	{
		if (body == null || (status != 200 && status != 409))
		{
			return null;
		}
		try (JsonReader reader = new JsonReader(new StringReader(body)))
		{
			BigInteger id = null;
			long at = -1;
			Boolean reconcile = null;
			boolean failed = false;
			String error = null, turn = null;
			reader.beginObject();
			while (reader.hasNext())
			{
				String name = reader.nextName();
				JsonToken type = reader.peek();
				if (name.equals(status == 200 ? "acceptedThrough" : "expectedSequence") && id == null && type == JsonToken.STRING)
				{
					String decimal = reader.nextString();
					if (!decimal.matches(DECIMAL))
					{
						return null;
					}
					id = new BigInteger(decimal);
				}
				else if (name.equals("turn") && turn == null && type == JsonToken.STRING)
				{
					turn = reader.nextString();
					if (!turn.matches(DECIMAL))
					{
						return null;
					}
				}
				else if (status == 200 && name.equals("receivedAt") && at == -1 && type == JsonToken.NUMBER)
				{
					at = Long.parseLong(reader.nextString());
					if (at < 0 || at > MAX_TIME)
					{
						return null;
					}
				}
				else if (status == 200 && name.equals("reconcile") && reconcile == null && type == JsonToken.BOOLEAN)
				{
					reconcile = reader.nextBoolean();
				}
				else if (status == 409 && name.equals("ok") && !failed && type == JsonToken.BOOLEAN && !reader.nextBoolean())
				{
					failed = true;
				}
				else if (status == 409 && name.equals("error") && error == null && type == JsonToken.STRING)
				{
					error = reader.nextString();
				}
				else
				{
					return null;
				}
			}
			reader.endObject();
			if (reader.peek() != JsonToken.END_DOCUMENT)
			{
				return null;
			}
			if (status == 200)
			{
				return id != null && at >= 0 && reconcile != null && turn != null ? new Reply(id, at, reconcile, turn, false) : null;
			}
			if (!failed)
			{
				return null;
			}
			if ("turn".equals(error))
			{
				return id != null && turn != null ? new Reply(id, -1, false, turn, true) : null;
			}
			if (turn == null && (("gap".equals(error) && id != null) || ("sequence_conflict".equals(error) && id == null)))
			{
				return new Reply(id, -1, false, null, false);
			}
		}
		catch (IOException | IllegalStateException | NumberFormatException ignored)
		{
		}
		return null;
	}
}
