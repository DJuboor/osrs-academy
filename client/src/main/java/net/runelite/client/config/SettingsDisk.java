package net.runelite.client.config;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;

/** academy: what {@link SettingsFile} asks of a computer's disk that a browser has not (its build leaves these calls out: webclient/tools/absent.txt). */
final class SettingsDisk
{
	/** Longer than any write takes: a client that hangs holding the lock does not hold up this one for good. */
	private static final long PATIENCE_MS = 3000;

	/** [bytes] as [f], on the disk itself when this returns: a power cut after the move that follows finds them there. */
	static void write(File f, byte[] bytes) throws IOException
	{
		try (FileOutputStream out = new FileOutputStream(f))
		{
			out.write(bytes);
			out.getFD().sync();
		}
	}

	/** The lock every client of this folder writes under; without one (a disk that has none) the write goes on. */
	static AutoCloseable lock(File f)
	{
		RandomAccessFile file = null;
		try
		{
			file = new RandomAccessFile(f, "rw");
			for (long until = System.currentTimeMillis() + PATIENCE_MS; ; Thread.sleep(20))
			{
				FileLock lock = file.getChannel().tryLock();
				if (lock != null)
				{
					return file; // closing it lets go
				}
				if (System.currentTimeMillis() > until)
				{
					System.err.println("settings: another client holds the file");
					return file;
				}
			}
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
		}
		catch (IOException | RuntimeException e)
		{
			System.err.println("settings: no lock: " + e);
		}
		RandomAccessFile open = file;
		return () ->
		{
			if (open != null)
			{
				open.close();
			}
		};
	}

	private SettingsDisk()
	{
	}
}
