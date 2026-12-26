package com.clicklogger;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.client.util.Filepath;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Writes real files to a temporary folder. */
public class ClickLogWriterTest
{
	private static final String PREFIX = "1000 time\t";
	private static final String HEADER = PREFIX + "Click Logger version 1.0.0\n" + PREFIX + "Logged in player is Me\n";
	private static final int TIMEOUT_SECONDS = 5;

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private ClickLogWriter writer;

	@Before
	public void createWriter()
	{
		writer = new ClickLogWriter(() -> Filepath.Unchecked.getRooted(folder.getRoot().toPath()), "1.0.0");
	}

	@After
	public void shutDownWriter()
	{
		writer.shutdown();
	}

	@Test
	public void noFilesAreCreatedWithoutClicks() throws Exception
	{
		writer.startSession("Me", "Me", 1);
		writer.flush();
		closeFiles();
		assertArrayEquals(new String[0], folder.getRoot().list());
	}

	@Test
	public void linesKeepTheirOrderAfterOneHeader() throws Exception
	{
		writer.startSession("Me", "Me", 1);
		writer.write(false, PREFIX, "first");
		writer.write(false, PREFIX, "second");
		writer.write(false, PREFIX, "third");
		closeFiles();
		assertEquals(HEADER + "first\nsecond\nthird\n", read("click_log-1.txt"));
		assertFalse(file("skilling_log-1.txt").exists());
	}

	@Test
	public void skillingClicksGoToTheirOwnFile() throws Exception
	{
		writer.startSession("Me", "Me", 1);
		writer.write(false, PREFIX, "fight");
		writer.write(true, PREFIX, "fish");
		closeFiles();
		assertEquals(HEADER + "fight\n", read("click_log-1.txt"));
		assertEquals(HEADER + "fish\n", read("skilling_log-1.txt"));
	}

	@Test
	public void newSessionStartsANewFile() throws Exception
	{
		writer.startSession("Me", "Me", 1);
		writer.write(false, PREFIX, "old");
		writer.startSession("Me", "Me", 2);
		writer.write(false, PREFIX, "new");
		closeFiles();
		assertEquals(HEADER + "old\n", read("click_log-1.txt"));
		assertEquals(HEADER + "new\n", read("click_log-2.txt"));
	}

	@Test
	public void nothingIsWrittenOutsideASession() throws Exception
	{
		writer.write(false, PREFIX, "before");
		writer.startSession("Me", "Me", 1);
		writer.endSession();
		writer.write(false, PREFIX, "after");
		closeFiles();
		assertArrayEquals(new String[0], folder.getRoot().list());
	}

	@Test
	public void shutdownWritesQueuedLinesAndDropsLaterOnes() throws Exception
	{
		writer.startSession("Me", "Me", 1);
		writer.write(false, PREFIX, "queued");
		writer.shutdown();
		writer.write(false, PREFIX, "late");
		assertEquals(HEADER + "queued\n", read("click_log-1.txt"));
		assertTrue("must not make the client wait", writer.closeFiles().isDone());
	}

	@Test
	public void failedFileIsNotRetriedUntilTheNextSession() throws Exception
	{
		AtomicInteger attempts = new AtomicInteger();
		ClickLogWriter failingWriter = new ClickLogWriter(() ->
		{
			attempts.incrementAndGet();
			throw new IOException("disk full (expected by this test)");
		}, "1.0.0");
		failingWriter.startSession("Me", "Me", 1);
		failingWriter.write(false, PREFIX, "first");
		failingWriter.write(false, PREFIX, "second");
		failingWriter.startSession("Me", "Me", 2);
		failingWriter.write(false, PREFIX, "third");
		failingWriter.shutdown();
		assertEquals(2, attempts.get());
	}

	private void closeFiles() throws Exception
	{
		writer.closeFiles().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
	}

	private File file(String name)
	{
		return new File(new File(folder.getRoot(), "Me"), name);
	}

	private String read(String name) throws IOException
	{
		return Files.readString(file(name).toPath());
	}
}
