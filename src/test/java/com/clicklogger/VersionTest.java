package com.clicklogger;

import static org.junit.Assert.assertEquals;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import org.junit.Test;

/**
 * The version is written in three places: the header line of every log, runelite-plugin.properties (what the
 * Plugin Hub shows) and build.gradle. This catches a release where one was bumped and the others were not.
 * Test-only: it reads the project files, and none of this ships in the plugin.
 */
public class VersionTest
{
	@Test
	public void versionMatchesEverywhere() throws Exception
	{
		assertEquals(ClickLoggerPlugin.VERSION, valueOf("runelite-plugin.properties", "version="));
		assertEquals(ClickLoggerPlugin.VERSION, valueOf("build.gradle", "version = ").replace("'", ""));
	}

	private static String valueOf(String file, String key) throws Exception
	{
		List<String> lines = Files.readAllLines(Paths.get(file), StandardCharsets.UTF_8);
		for (String line : lines)
		{
			if (line.startsWith(key))
			{
				return line.substring(key.length()).trim();
			}
		}
		throw new AssertionError(key + " not found in " + file);
	}
}
