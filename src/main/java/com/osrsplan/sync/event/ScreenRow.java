package com.osrsplan.sync.event;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonPrimitive;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

/**
 * One {@code screen.w} row: {@code [componentId, text, itemId, qty]}. A row has text, an item or
 * both; the part it lacks is {@code null}, so the later positions keep their place.
 */
@Getter
@EqualsAndHashCode
@ToString
public final class ScreenRow
{
	/** The component's packed id (interface and child); a created child carries its parent's. */
	private final int component;
	/** The text as the game holds it, or null for none. */
	private final String text;
	/** The item id, or null for none. */
	private final Integer item;
	/** The item quantity, or null when there is no item. */
	private final Integer qty;

	public ScreenRow(int component, String text, Integer item, Integer qty)
	{
		this.component = component;
		this.text = text;
		this.item = item;
		this.qty = qty;
	}

	public JsonArray toJson()
	{
		JsonArray a = new JsonArray();
		a.add(component);
		if (text == null)
		{
			a.add(JsonNull.INSTANCE);
		}
		else
		{
			a.add(text);
		}
		a.add(item == null ? JsonNull.INSTANCE : new JsonPrimitive(item));
		a.add(qty == null ? JsonNull.INSTANCE : new JsonPrimitive(qty));
		return a;
	}
}
