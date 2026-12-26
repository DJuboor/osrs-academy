package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ProtocolDelayedStateChangeTest {
	@Test
	public void anUpdateForAComponentThatIsNotLoadedIsDropped() {
		Component[][] saved = InterfaceList.components;
		try {
			InterfaceList.components = new Component[1000][];
			Component loaded = new Component();
			InterfaceList.components[548] = new Component[] {loaded};
			DelayedStateChange.setComponentTextServer(JagString.of("Getting started"), 999 << 16 | 4); // 999 isn't loaded
			DelayedStateChange.setComponentTextServer(JagString.of("Loaded"), 548 << 16);
			Protocol.applyDelayedStateChanges(); // no NullPointerException
			assertEquals("Loaded", loaded.text.toString());
		} finally {
			InterfaceList.components = saved;
			DelayedStateChange.clear();
		}
	}

	@Test
	public void theFurnaceSlayerRingSlotNamesTheEternalRingWhenItShowsIt() {
		Component[][] saved = InterfaceList.components;
		try {
			InterfaceList.components = new Component[1000][];
			Component[] furnace = new Component[36];
			for (int i = 0; i < furnace.length; i++) furnace[i] = new Component();
			InterfaceList.components[446] = furnace;
			DelayedStateChange.setComponentObjServer(Protocol.FURNACE_SLAYER_RING, 170, Protocol.ETERNAL_SLAYER_RING);
			Protocol.applyDelayedStateChanges();
			assertEquals("<col=ff9040>Slayer ring (eternal)", furnace[35].optionBase.toString());
			DelayedStateChange.setComponentObjServer(Protocol.FURNACE_SLAYER_RING, 170, 13281);
			Protocol.applyDelayedStateChanges();
			assertEquals("<col=ff9040>Slayer Ring", furnace[35].optionBase.toString());
			DelayedStateChange.setComponentObjServer(Protocol.FURNACE_SLAYER_RING, 170, Protocol.GATHERERS_RING);
			Protocol.applyDelayedStateChanges();
			assertEquals("<col=ff9040>Gatherer's ring", furnace[35].optionBase.toString());
			DelayedStateChange.setComponentObjServer(Protocol.FURNACE_SLAYER_RING, 170, Protocol.ETERNAL_GATHERERS_RING);
			Protocol.applyDelayedStateChanges();
			assertEquals("<col=ff9040>Gatherer's ring (eternal)", furnace[35].optionBase.toString());
		} finally {
			InterfaceList.components = saved;
			DelayedStateChange.clear();
		}
	}
}
