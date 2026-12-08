package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import net.runelite.api.events.AnimationChanged;
import net.runelite.client.eventbus.Subscribe;

/** {@code anim}: each animation change of the local player ({@code -1} when it stops). No one else's. */
public class AnimCollector implements Collector
{
	private final SyncContext ctx;

	public AnimCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@Subscribe
	public void onAnimationChanged(AnimationChanged e)
	{
		changed(ctx.game().actor(e.getActor()));
	}

	void changed(ActorRef actor)
	{
		if (actor != null && actor.isSelf())
		{
			ctx.emit(Events.anim(ctx.now(), ctx.tick(), actor.getAnim()));
		}
	}
}
