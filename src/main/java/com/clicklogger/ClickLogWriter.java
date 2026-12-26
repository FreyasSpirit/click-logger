package com.clicklogger;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

/**
 * Owns the log files. Every public method only queues work: all file access happens on one
 * background thread, in the order it was queued. Files are created when their first line is written.
 */
@Slf4j
final class ClickLogWriter
{
	/** Combat Logger ends lines with '\n' on every platform, so the two logs split the same way. */
	private static final char NEWLINE = '\n';
	private static final int SHUTDOWN_TIMEOUT_SECONDS = 2;

	interface DirectorySupplier
	{
		Filepath get() throws IOException;
	}

	private final DirectorySupplier rootDir;
	private final String version;
	private final ExecutorService executor = Executors.newSingleThreadExecutor(
		new ThreadFactoryBuilder().setNameFormat("click-logger-writer").setDaemon(true).build());

	// Only touched on the writer thread
	private Session session;

	ClickLogWriter(DirectorySupplier rootDir, String version)
	{
		this.rootDir = rootDir;
		this.version = version;
	}

	/** Closes any open files and starts a new pair of (not yet created) files for this player. */
	void startSession(String player, String folder, long epochMs)
	{
		submit(() ->
		{
			closeSession();
			session = new Session(player, folder, epochMs);
		});
	}

	void endSession()
	{
		submit(this::closeSession);
	}

	void write(boolean skillingFile, String prefix, String line)
	{
		submit(() ->
		{
			if (session != null)
			{
				LogFile file = skillingFile ? session.skilling : session.combat;
				file.append(prefix, line);
			}
		});
	}

	void flush()
	{
		submit(() ->
		{
			if (session != null)
			{
				session.combat.flush();
				session.skilling.flush();
			}
		});
	}

	/**
	 * Queues a flush-and-close of the open files, keeping the writer usable. The returned future completes
	 * once every line queued before it is on disk, so the client can wait for it while it shuts down.
	 */
	Future<?> closeFiles()
	{
		try
		{
			return executor.submit(this::closeSession);
		}
		catch (RejectedExecutionException e)
		{
			// Already shut down, so every line is on disk and there is nothing to wait for
			return CompletableFuture.completedFuture(null);
		}
	}

	/** Flushes and closes everything, waiting briefly for queued lines to be written. */
	void shutdown()
	{
		submit(this::closeSession);
		executor.shutdown();
		try
		{
			if (!executor.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS))
			{
				log.warn("Click Logger writer did not finish in time");
			}
		}
		catch (InterruptedException e)
		{
			// Thread.interrupt is not allowed on the Plugin Hub, so the interrupt flag is not restored
			log.warn("Click Logger interrupted while closing its log files");
		}
	}

	/** Queues a task for the writer thread. Dropped if the writer has already been shut down. */
	private void submit(Runnable task)
	{
		try
		{
			executor.execute(task);
		}
		catch (RejectedExecutionException e)
		{
			log.debug("Click Logger writer is shut down, dropping a task");
		}
	}

	private void closeSession()
	{
		if (session != null)
		{
			session.combat.close();
			session.skilling.close();
			session = null;
		}
	}

	private final class Session
	{
		final LogFile combat;
		final LogFile skilling;

		Session(String player, String folder, long epochMs)
		{
			combat = new LogFile(player, folder, "click_log-" + epochMs + ".txt");
			skilling = new LogFile(player, folder, "skilling_log-" + epochMs + ".txt");
		}
	}

	private final class LogFile
	{
		final String player;
		final String folder;
		final String name;
		BufferedWriter writer;
		/** Set after a write fails, so a broken file warns once instead of on every click. */
		boolean failed;

		LogFile(String player, String folder, String name)
		{
			this.player = player;
			this.folder = folder;
			this.name = name;
		}

		void append(String prefix, String line)
		{
			if (failed)
			{
				return;
			}
			try
			{
				if (writer == null)
				{
					openWithHeader(prefix);
				}
				writer.write(line);
				writer.write(NEWLINE);
			}
			catch (IOException | RuntimeException e)
			{
				failed = true;
				log.warn("Click Logger could not write {}; no more clicks go to this file until the next log starts", name, e);
				close();
			}
		}

		private void openWithHeader(String prefix) throws IOException
		{
			Filepath directory = rootDir.get().joinSegment(folder);
			directory.createDirectories();
			writer = directory.joinSegment(name).openBufferedWriter(
				StandardOpenOption.CREATE, StandardOpenOption.APPEND, StandardOpenOption.WRITE);
			writer.write(prefix + "Click Logger version " + version);
			writer.write(NEWLINE);
			writer.write(prefix + "Logged in player is " + player);
			writer.write(NEWLINE);
		}

		void flush()
		{
			if (writer == null)
			{
				return;
			}
			try
			{
				writer.flush();
			}
			catch (IOException e)
			{
				log.warn("Click Logger could not flush {}", name, e);
			}
		}

		void close()
		{
			if (writer == null)
			{
				return;
			}
			try
			{
				writer.close();
			}
			catch (IOException e)
			{
				log.warn("Click Logger could not close {}", name, e);
			}
			writer = null;
		}
	}
}
