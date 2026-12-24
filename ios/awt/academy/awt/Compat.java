package academy.awt;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.stream.Collector;
import java.util.stream.Collectors;

/** JDK methods the runtime's class library lacks; the build points the client's calls here (tools/Backport). */
public final class Compat {
	public static byte[] readAllBytes(InputStream in) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buffer = new byte[8192];
		for (int n; (n = in.read(buffer)) > 0; ) {
			out.write(buffer, 0, n);
		}
		return out.toByteArray();
	}

	public static Matcher appendReplacement(Matcher m, StringBuilder out, String replacement) {
		StringBuffer b = new StringBuffer();
		m.appendReplacement(b, replacement);
		out.append(b);
		return m;
	}

	public static StringBuilder appendTail(Matcher m, StringBuilder out) {
		StringBuffer b = new StringBuffer();
		m.appendTail(b);
		return out.append(b);
	}

	public static String replaceAll(Matcher m, Function<MatchResult, String> replacer) {
		m.reset();
		StringBuffer b = new StringBuffer();
		while (m.find()) {
			m.appendReplacement(b, replacer.apply(m));
		}
		m.appendTail(b);
		return b.toString();
	}

	public static <T, K, U> Collector<T, ?, java.util.Map<K, U>> toUnmodifiableMap(Function<? super T, ? extends K> key, Function<? super T, ? extends U> value) {
		return Collectors.collectingAndThen(Collectors.toMap(key, value), Collections::unmodifiableMap);
	}

	public static String encode(String s, java.nio.charset.Charset charset) {
		try {
			return java.net.URLEncoder.encode(s, charset.name());
		} catch (java.io.UnsupportedEncodingException e) {
			throw new IllegalArgumentException(e);
		}
	}

	public static String decode(String s, java.nio.charset.Charset charset) {
		try {
			return java.net.URLDecoder.decode(s, charset.name());
		} catch (java.io.UnsupportedEncodingException e) {
			throw new IllegalArgumentException(e);
		}
	}

	public static int getParameterCount(Method m) {
		return m.getParameterTypes().length;
	}

	public static boolean isBlank(String s) {
		return s.trim().isEmpty();
	}

	private Compat() {
	}

	/** Arrays.mismatch over two ranges (Java 9): the first index from the ranges' starts where they differ, -1 for none. */
	public static int mismatch(int[] a, int aFrom, int aTo, int[] b, int bFrom, int bTo) {
		int n = Math.min(aTo - aFrom, bTo - bFrom);
		for (int i = 0; i < n; i++) {
			if (a[aFrom + i] != b[bFrom + i]) {
				return i;
			}
		}
		return aTo - aFrom == bTo - bFrom ? -1 : n;
	}
}
