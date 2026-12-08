package com.osrsplan.sync.event;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonPrimitive;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

/**
 * One {@code screen.w} row: {@code [componentId, text, itemId, qty, child]}. A row has text, an item
 * or both; the part it lacks is {@code null}, so the later positions keep their place. {@code child}
 * is the index of a child the component created at run time, or {@code null} for the component
 * itself.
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
	/** The created child's index under {@link #component}, or null for a static component. */
	private final Integer child;

	/** A row for a static component. */
	public ScreenRow(int component, String text, Integer item, Integer qty)
	{
		this(component, text, item, qty, null);
	}

	public ScreenRow(int component, String text, Integer item, Integer qty, Integer child)
	{
		this.component = component;
		this.text = text;
		this.item = item;
		this.qty = qty;
		this.child = child;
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
		a.add(child == null ? JsonNull.INSTANCE : new JsonPrimitive(child));
		return a;
	}
}
