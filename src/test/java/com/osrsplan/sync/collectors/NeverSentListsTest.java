package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Set;
import java.util.TreeSet;
import org.junit.Test;

/**
 * The fixed lists of NPCs and objects never sent, pinned id by id. The literals were read from the
 * 1.13.9 gamevals by name; the RuneLite lists come from the 1.13.9 client's own plugin classes.
 */
public class NeverSentListsTest
{
	private static Set<Integer> of(int... ids)
	{
		Set<Integer> out = new TreeSet<>();
		for (int id : ids)
		{
			out.add(id);
		}
		return out;
	}

	/** Every object id the 1.13.9 hunter plugin follows: its trap switch and its crab trap map. */
	private static final Set<Integer> HUNTER_PLUGIN = of(
		721, 2025, 2026, 2028, 2029, 8731, 8732, 8734, 8972, 8974, 8985, 8986, 8987, 8990, 8992, 8993, 8996, 8997,
		9000, 9002, 9003, 9004, 9005, 9341, 9343, 9344, 9345, 9346, 9347, 9348, 9349, 9373, 9374, 9375, 9376, 9377,
		9378, 9379, 9380, 9381, 9382, 9383, 9384, 9385, 9386, 9387, 9388, 9390, 9391, 9392, 9393, 9394, 9396, 9397,
		19215, 19217, 19218, 19223, 19224, 19225, 19226, 19851, 20128, 20129, 20130, 20131, 20648, 20649, 20650,
		20651, 28824, 28827, 28828, 28829, 28830, 28831, 50716, 50717, 50718, 50719, 50721, 50722, 50723, 50724,
		50725, 50726, 50727, 50728, 50729, 50730, 50731, 58884, 58885, 58886, 58887, 58888, 58889, 58890, 58891,
		58892, 58893, 58894, 58895, 58896, 58897, 58898, 58899, 58900, 58901, 58902, 58903, 62196, 62197, 62198,
		62199, 62200, 62522, 62523, 62524, 62525, 62526, 62527, 62528, 62529, 62530, 62531);

	/** Every NPC id in the 1.13.9 random events plugin's event list. */
	private static final Set<Integer> RANDOM_EVENT_PLUGIN = of(
		307, 314, 322, 326, 327, 375, 376, 380, 390, 5426, 5429, 5436, 5437, 5438, 5439, 5440, 5441, 5510, 6738,
		6743, 6744, 6746, 6747, 6748, 6749, 6750, 6751, 6752, 6753, 6754, 6755, 12551, 12552);

	@Test
	public void hunterTrapsAreEveryTrapIdThePinnedListHolds()
	{
		assertEquals(of(
			721, 2025, 2026, 2028, 2029, 8730, 8731, 8732, 8733, 8734, 8972, 8973, 8974, 8985, 8986, 8987, 8988,
			8989, 8990, 8991, 8992, 8993, 8996, 8997, 8998, 8999, 9000, 9001, 9002, 9003, 9004, 9005, 9158, 9257,
			9341, 9342, 9343, 9344, 9345, 9346, 9347, 9348, 9349, 9373, 9374, 9375, 9376, 9377, 9378, 9379, 9380,
			9381, 9382, 9383, 9384, 9385, 9386, 9387, 9388, 9389, 9390, 9391, 9392, 9393, 9394, 9395, 9396, 9397,
			19215, 19216, 19217, 19218, 19219, 19223, 19224, 19225, 19226, 19227, 19228, 19229, 19230, 19231, 19232,
			19233, 19234, 19235, 19236, 19237, 19238, 19239, 19240, 19241, 19242, 19243, 19244, 19245, 19246, 19247,
			19248, 19249, 19250, 19251, 19252, 19253, 19254, 19255, 19256, 19257, 19258, 19259, 19260, 19261, 19262,
			19263, 19264, 19265, 19266, 19267, 19268, 19269, 19270, 19271, 19272, 19273, 19274, 19275, 19276, 19277,
			19278, 19279, 19280, 19281, 19282, 19283, 19284, 19285, 19286, 19287, 19288, 19289, 19290, 19291, 19292,
			19293, 19294, 19295, 19296, 19297, 19298, 19299, 19300, 19301, 19302, 19303, 19304, 19305, 19306, 19307,
			19308, 19309, 19310, 19311, 19312, 19313, 19314, 19315, 19316, 19317, 19318, 19319, 19320, 19321, 19322,
			19323, 19324, 19325, 19326, 19327, 19328, 19329, 19330, 19331, 19332, 19333, 19334, 19335, 19336, 19851,
			20128, 20129, 20130, 20131, 20647, 20648, 20649, 20650, 20651, 20652, 26457, 28824, 28825, 28826, 28827,
			28828, 28829, 28830, 28831, 28832, 28833, 28834, 50716, 50717, 50718, 50719, 50720, 50721, 50722, 50723,
			50724, 50725, 50726, 50727, 50728, 50729, 50730, 50731, 51363, 51673, 51674, 51675, 51676, 51677, 51678,
			51679, 51680, 51681, 51682, 51683, 51684, 51685, 51686, 51687, 51688, 51689, 51690, 51691, 51692, 51693,
			51694, 51695, 51696, 51697, 51698, 51699, 51700, 51701, 51702, 51703, 51704, 51705, 51706, 51707, 51708,
			51709, 51710, 51711, 51712, 51713, 51714, 51715, 51716, 51717, 53000, 53001, 53006, 53024, 53025, 53026,
			53027, 53028, 53029, 53030, 53031, 53032, 53036, 53037, 53038, 53039, 53040, 53041, 53042, 53043, 53044,
			58884, 58885, 58886, 58887, 58888, 58889, 58890, 58891, 58892, 58893, 58894, 58895, 58896, 58897, 58898,
			58899, 58900, 58901, 58902, 58903, 58904, 58905, 58906, 58907, 58908, 58909, 58910, 58911, 58912, 62196,
			62197, 62198, 62199, 62200, 62522, 62523, 62524, 62525, 62526, 62527, 62528, 62529, 62530, 62531, 63335,
			63336, 63337, 63338), new TreeSet<>(ObjCollector.HUNTER_TRAPS));
	}

	@Test
	public void everyTrapTheHunterPluginFollowsIsATrap()
	{
		assertEquals(126, HUNTER_PLUGIN.size());
		Set<Integer> missing = new TreeSet<>(HUNTER_PLUGIN);
		missing.removeAll(ObjCollector.HUNTER_TRAPS);
		assertEquals("hunter plugin ids missing from the list", of(), missing);
	}

	@Test
	public void litFiresAreEveryColourOfFireAndForestryCampfire()
	{
		assertEquals(of(20000, 20001, 26185, 26186, 26575, 26576, 49927, 49928, 49929, 49930, 49931, 49932),
			new TreeSet<>(ObjCollector.LIT_FIRES));
	}

	@Test
	public void seedFlowersAreEveryColour()
	{
		assertEquals(of(2980, 2981, 2982, 2983, 2984, 2985, 2986, 2987, 2988), new TreeSet<>(ObjCollector.SEED_FLOWERS));
	}

	@Test
	public void questTrapsAreEveryStateOfEachTrapAQuestHasThePlayerSet()
	{
		assertEquals(of(10290, 10291, 10292, 19980, 19981, 19982, 19983, 50879, 50880, 50881, 51360, 51361, 52976,
			52994, 52995, 52996, 53269, 53272, 53273, 53274, 53275), new TreeSet<>(ObjCollector.QUEST_TRAPS));
	}

	@Test
	public void playerPlacedIsTheFourListsTogether()
	{
		Set<Integer> all = new TreeSet<>(ObjCollector.HUNTER_TRAPS);
		all.addAll(ObjCollector.QUEST_TRAPS);
		all.addAll(ObjCollector.LIT_FIRES);
		all.addAll(ObjCollector.SEED_FLOWERS);
		assertEquals(383, all.size());
		assertEquals(all, new TreeSet<>(ObjCollector.PLAYER_PLACED));
	}

	@Test
	public void thrallsAreEveryPlayerThrallId()
	{
		assertEquals(of(10878, 10879, 10880, 10881, 10882, 10883, 10884, 10885, 10886, 15569, 15570, 15571, 15642,
			15643, 15644, 15701, 15702, 15703, 15704, 15705, 15706, 15707, 15708, 15709),
			new TreeSet<>(NpcCollector.THRALLS));
	}

	@Test
	public void randomEventsAreEveryRandomEventNpc()
	{
		assertEquals(of(
			307, 312, 314, 321, 322, 323, 325, 326, 327, 330, 332, 333, 334, 337, 338, 339, 340, 341, 342, 343, 344,
			345, 346, 347, 348, 349, 350, 351, 352, 353, 354, 355, 356, 357, 358, 359, 360, 361, 362, 363, 364, 365,
			366, 367, 368, 369, 370, 371, 372, 373, 374, 375, 376, 379, 380, 381, 382, 383, 390, 391, 393, 3235,
			5426, 5427, 5428, 5429, 5430, 5431, 5432, 5436, 5437, 5438, 5439, 5440, 5441, 5444, 5458, 5459, 5460,
			5461, 5462, 5463, 5464, 5465, 5466, 5467, 5468, 5469, 5470, 5471, 5472, 5473, 5474, 5475, 5476, 5477,
			5478, 5479, 5480, 5481, 5482, 5483, 5484, 5485, 5486, 5487, 5488, 5489, 5490, 5491, 5492, 5493, 5494,
			5495, 5496, 5497, 5498, 5499, 5500, 5501, 5502, 5503, 5504, 5505, 5506, 5507, 5508, 5509, 5510, 5899,
			5900, 5901, 5902, 5903, 6738, 6739, 6740, 6741, 6742, 6743, 6744, 6745, 6746, 6747, 6748, 6749, 6750,
			6751, 6752, 6753, 6754, 6755, 7414, 10444, 11156, 12551, 12552, 13443, 13444, 13445, 13446),
			new TreeSet<>(NpcCollector.RANDOM_EVENTS));
	}

	@Test
	public void everyNpcTheRandomEventsPluginListsIsARandomEvent()
	{
		Set<Integer> missing = new TreeSet<>(RANDOM_EVENT_PLUGIN);
		missing.removeAll(NpcCollector.RANDOM_EVENTS);
		assertEquals(of(), missing);
	}

	@Test
	public void gravesAreEveryIdFromTheFirstPlainGraveToTheLastAngel()
	{
		assertFalse(NpcCollector.isGrave(9855));
		assertTrue(NpcCollector.isGrave(9856));
		assertTrue(NpcCollector.isGrave(10111));
		assertTrue(NpcCollector.isGrave(10367));
		assertFalse(NpcCollector.isGrave(10368));
	}

	@Test
	public void everyListedIdIsNeverSent()
	{
		for (int id : NpcCollector.THRALLS)
		{
			assertTrue(NpcCollector.neverSent(id));
		}
		for (int id : NpcCollector.RANDOM_EVENTS)
		{
			assertTrue(NpcCollector.neverSent(id));
		}
		assertTrue(NpcCollector.neverSent(9856));
		assertFalse("a guard", NpcCollector.neverSent(3010));
	}
}
