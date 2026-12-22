package com.ik4w4.hermes;

/**
 * The hand-rolled JSON reader behind {@code config/hermes.json}: a single
 * string- and escape-aware pass that tracks brace depth, so a key mentioned
 * inside a string value or a nested object can never shadow the real one.
 * With duplicate top-level keys the LAST one wins.
 *
 * <p>Pure: no file access, no Minecraft types, so it can be unit tested
 * against hostile input without launching the game.
 */
public final class HermesConfigParser {
	private HermesConfigParser() {
	}

	/**
	 * The raw value text for a top-level {@code key}, or null when the key is
	 * absent. A quoted value comes back with its quotes; a nested object or
	 * array comes back whole.
	 */
	public static String readRaw(String json, String key) {
		if (json == null || key == null) {
			return null;
		}
		String needle = "\"" + key + "\"";
		String found = null;
		int depth = 0;
		boolean inString = false;
		boolean escaped = false;
		int n = json.length();
		for (int i = 0; i < n; i++) {
			char c = json.charAt(i);
			if (inString) {
				if (escaped) {
					escaped = false;
				} else if (c == '\\') {
					escaped = true;
				} else if (c == '"') {
					inString = false;
				}
				continue;
			}
			if (c == '"') {
				if (depth == 1 && json.startsWith(needle, i)) {
					int colon = i + needle.length();
					while (colon < n && Character.isWhitespace(json.charAt(colon))) {
						colon++;
					}
					if (colon < n && json.charAt(colon) == ':') {
						int start = colon + 1;
						while (start < n && Character.isWhitespace(json.charAt(start))) {
							start++;
						}
						int end = valueEnd(json, start);
						String raw = json.substring(start, Math.min(end, n)).trim();
						if (!raw.isEmpty()) {
							found = raw;
						}
						// Resume after the value. A nested value was consumed
						// whole (see valueEnd), so the depth counter never saw
						// its braces and stays correct for the rest of the file.
						i = end - 1;
						continue;
					}
				}
				inString = true;
				continue;
			}
			if (c == '{' || c == '[') {
				depth++;
			} else if (c == '}' || c == ']') {
				depth--;
			}
		}
		if (found != null && found.length() >= 2
				&& found.startsWith("\"") && found.endsWith("\"")) {
			found = found.substring(1, found.length() - 1);
		}
		return found;
	}

	/**
	 * Where the value starting at {@code start} ends.
	 *
	 * <p>A quoted value ends at its closing quote (commas inside it included).
	 * A nested object or array ends at its matching close, scanned with string
	 * and escape awareness — the earlier version stopped at the first comma or
	 * brace, which truncated the value AND left the depth counter one brace
	 * short for the rest of the file, so every later top-level key was read at
	 * the wrong depth and silently ignored.
	 */
	private static int valueEnd(String json, int start) {
		int n = json.length();
		if (start >= n) {
			return n;
		}
		char first = json.charAt(start);
		if (first == '"') {
			int end = start + 1;
			boolean escaped = false;
			while (end < n) {
				char vc = json.charAt(end);
				if (escaped) {
					escaped = false;
				} else if (vc == '\\') {
					escaped = true;
				} else if (vc == '"') {
					end++;
					break;
				}
				end++;
			}
			return end;
		}
		if (first == '{' || first == '[') {
			int depth = 0;
			boolean inString = false;
			boolean escaped = false;
			int end = start;
			while (end < n) {
				char vc = json.charAt(end);
				if (inString) {
					if (escaped) {
						escaped = false;
					} else if (vc == '\\') {
						escaped = true;
					} else if (vc == '"') {
						inString = false;
					}
				} else if (vc == '"') {
					inString = true;
				} else if (vc == '{' || vc == '[') {
					depth++;
				} else if (vc == '}' || vc == ']') {
					depth--;
					if (depth == 0) {
						end++;
						break;
					}
				}
				end++;
			}
			return end;
		}
		int end = start;
		while (end < n && json.charAt(end) != ',' && json.charAt(end) != '}') {
			end++;
		}
		return end;
	}

	/** A double from the file, or the fallback for a missing, bad or non-finite value. */
	public static double readDouble(String json, String key, double fallback) {
		String raw = readRaw(json, key);
		if (raw == null) {
			return fallback;
		}
		try {
			double value = Double.parseDouble(raw);
			// parseDouble accepts the literals NaN and Infinity, and clamp()
			// propagates NaN straight through — a hand-edited
			// "spoolUpSeconds": NaN would poison the scrub math and be written
			// back on every save.
			return Double.isFinite(value) ? value : fallback;
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	/** A boolean from the file, or the fallback for anything else. */
	public static boolean readBoolean(String json, String key, boolean fallback) {
		String raw = readRaw(json, key);
		if (raw == null) {
			return fallback;
		}
		if ("true".equals(raw)) {
			return true;
		}
		if ("false".equals(raw)) {
			return false;
		}
		return fallback;
	}
}
