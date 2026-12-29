package com.osrsplan.sync;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.runelite.client.util.Filepath;

/**
 * The renewal keys on this computer, one small file for each linked character and market. RuneLite does not copy this folder
 * to other computers, unlike settings. Every method reads or writes the disk: never call one on the client or Swing thread.
 */
final class LinkStore
{
	interface Folder
	{
		Filepath open() throws IOException;
	}

	/** A key, and the one to replace it with if a renewal has been asked for. Both are secrets. */
	static final class Link
	{
		final String key, next;

		Link(String key, String next)
		{
			this.key = key;
			this.next = next;
		}

		@Override
		public boolean equals(Object other)
		{
			return other instanceof Link && key.equals(((Link)other).key) && Objects.equals(next, ((Link)other).next);
		}

		@Override
		public int hashCode()
		{
			return key.hashCode();
		}
		@Override
		public String toString()
		{
			return "Link[redacted]";
		}
	}

	private static final String SUFFIX = ".json";
	private final Folder folder;
	private final Gson gson;

	LinkStore(Folder folder, Gson gson)
	{
		this.folder = folder;
		this.gson = gson;
	}

	/** Null when nothing usable is saved under this name. */
	Link load(String name) throws IOException
	{
		return read(folder.open().joinSegment(name + SUFFIX));
	}

	private Link read(Filepath file) throws IOException
	{
		String text;
		try
		{
			if (!file.isFile() || file.size() > 1024)
			{
				return null;
			}
			try (InputStream in = file.openInputStream())
			{
				text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
		}
		catch (IOException error)
		{
			// Another client on this computer may have removed it just now. Then there is no link here.
			if (!file.isFile())
			{
				return null;
			}
			throw error;
		}
		try
		{
			Map<String, String> fields = DeviceAuthClient.strings(gson, text);
			boolean renewing = fields.containsKey("next");
			if (fields.size() != (renewing ? 3 : 2) || !"1".equals(fields.get("version")))
			{
				return null;
			}
			return new Link(DeviceAuthClient.secret(fields, "key"), renewing ? DeviceAuthClient.secret(fields, "next") : null);
		}
		catch (IllegalArgumentException damaged)
		{
			return null;
		}
	}

	/** On return the file is complete and on the disk. A crash leaves the old one or the new one, never a part. */
	void save(String name, Link link) throws IOException
	{
		JsonObject text = new JsonObject();
		text.addProperty("version", "1");
		text.addProperty("key", link.key);
		if (link.next != null)
		{
			text.addProperty("next", link.next);
		}
		Filepath home = folder.open();
		home.createDirectories();
		Filepath draft = home.createTempFile("link", ".tmp");
		try
		{
			draft.write(text.toString().getBytes(StandardCharsets.UTF_8));
			try (FileChannel channel = draft.openFileChannel(StandardOpenOption.WRITE))
			{
				channel.force(true);
			}
			draft.moveTo(home.joinSegment(name + SUFFIX), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		}
		catch (IOException failed)
		{
			draft.deleteIfExists();
			throw failed;
		}
	}

	void delete(String name) throws IOException
	{
		Filepath file = folder.open().joinSegment(name + SUFFIX);
		try
		{
			file.deleteIfExists();
		}
		// A file that is held open cannot be removed on every system, but the key can.
		catch (IOException held)
		{
			file.write(new byte[0], StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
		}
	}

	/** The names of the saved links that can be used. */
	List<String> names() throws IOException
	{
		Filepath home = folder.open();
		if (!home.isDirectory())
		{
			return List.of();
		}
		List<Filepath> files;
		try (Stream<Filepath> found = home.walk(1))
		{
			files = found.filter(f -> f.getFileName().endsWith(SUFFIX)).collect(Collectors.toList());
		}
		List<String> names = new ArrayList<>();
		for (Filepath file : files)
		{
			if (read(file) != null)
			{
				names.add(file.getFileName().substring(0, file.getFileName().length() - SUFFIX.length()));
			}
		}
		return names;
	}
}
