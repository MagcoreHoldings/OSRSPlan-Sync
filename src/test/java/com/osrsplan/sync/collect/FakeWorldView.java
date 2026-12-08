package com.osrsplan.sync.collect;

import net.runelite.api.Actor;
import net.runelite.api.AmbientSoundEffect;
import net.runelite.api.CollisionData;
import net.runelite.api.Deque;
import net.runelite.api.GraphicsObject;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.Projection;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/** A {@link WorldView} that only answers {@link #isInstance()}. */
class FakeWorldView implements WorldView
{
	private final boolean instance;

	FakeWorldView(boolean instance)
	{
		this.instance = instance;
	}

	@Override
	public boolean isInstance()
	{
		return instance;
	}

	@Override
	public int getId()
	{
		return 0;
	}

	@Override
	public boolean isTopLevel()
	{
		return true;
	}

	@Override
	public Deque<AmbientSoundEffect> getAmbientSoundEffects()
	{
		return null;
	}

	@Override
	public Scene getScene()
	{
		return null;
	}

	@Override
	public IndexedObjectSet<? extends Player> players()
	{
		return null;
	}

	@Override
	public IndexedObjectSet<? extends NPC> npcs()
	{
		return null;
	}

	@Override
	public IndexedObjectSet<? extends WorldEntity> worldEntities()
	{
		return null;
	}

	@Override
	public IndexedObjectSet<? extends WorldView> worldViews()
	{
		return null;
	}

	@Override
	public CollisionData[] getCollisionMaps()
	{
		return null;
	}

	@Override
	public int getPlane()
	{
		return 0;
	}

	@Override
	public int[][][] getTileHeights()
	{
		return null;
	}

	@Override
	public byte[][][] getTileSettings()
	{
		return null;
	}

	@Override
	public int getSizeX()
	{
		return 0;
	}

	@Override
	public int getSizeY()
	{
		return 0;
	}

	@Override
	public int getBaseX()
	{
		return 0;
	}

	@Override
	public int getBaseY()
	{
		return 0;
	}

	@Override
	public Projectile createProjectile(int a, int b, int c, int d, int e, int f, int g, int h, int i, int j, Actor actor,
		int k, int l)
	{
		return null;
	}

	@Override
	public Deque<GraphicsObject> getGraphicsObjects()
	{
		return null;
	}

	@Override
	public Tile getSelectedSceneTile()
	{
		return null;
	}

	@Override
	public int[][][] getInstanceTemplateChunks()
	{
		return null;
	}

	@Override
	public int[] getMapRegions()
	{
		return null;
	}

	@Override
	public boolean contains(WorldPoint point)
	{
		return false;
	}

	@Override
	public boolean contains(LocalPoint point)
	{
		return false;
	}

	@Override
	public Projection getMainWorldProjection()
	{
		return null;
	}

	@Override
	public Projection getCanvasProjection()
	{
		return null;
	}

	@Override
	public int getYellowClickAction()
	{
		return 0;
	}

	@Override
	public int getTileHeight(int x, int y, int plane)
	{
		return 0;
	}
}
