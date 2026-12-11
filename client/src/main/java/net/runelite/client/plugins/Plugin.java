package net.runelite.client.plugins;

/**
 * academy: RuneLite's Plugin without Guice: made and injected by net.runelite.client.RuneLite, started and stopped by
 * the PluginManager.
 */
public abstract class Plugin
{
	@Override
	public final int hashCode()
	{
		return super.hashCode();
	}

	@Override
	public final boolean equals(Object obj)
	{
		return super.equals(obj);
	}

	protected void startUp() throws Exception
	{
	}

	protected void shutDown() throws Exception
	{
	}

	public void resetConfiguration()
	{
	}

	public String getName()
	{
		return getClass().getAnnotation(PluginDescriptor.class).name();
	}
}
