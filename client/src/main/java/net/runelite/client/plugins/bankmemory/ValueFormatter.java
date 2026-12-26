/*
 * Copyright (c) 2020, Samuel Holloway
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.bankmemory;

import java.math.RoundingMode;
import java.text.DecimalFormat;

class ValueFormatter
{
	private final DecimalFormat formatter = new DecimalFormat("#,##0.##");
	private boolean showPositiveSign;

	ValueFormatter()
	{
		formatter.setRoundingMode(RoundingMode.DOWN);
	}

	String format(long value)
	{
		return sign(value) + formatter.format(value);
	}

	String formatAbbreviated(long value)
	{
		long absolute = Math.abs(value);
		double divisor;
		String suffix;
		if (absolute < 10_000)
		{
			divisor = 1;
			suffix = "";
		}
		else if (absolute < 1_000_000)
		{
			divisor = 1_000;
			suffix = "K";
		}
		else if (absolute < 1_000_000_000)
		{
			divisor = 1_000_000;
			suffix = "M";
		}
		else
		{
			divisor = 1_000_000_000;
			suffix = "B";
		}
		return sign(value) + formatter.format(value / divisor) + suffix;
	}

	private String sign(long value)
	{
		return showPositiveSign && value >= 0 ? "+" : "";
	}

	void setShowPositiveSign(boolean show)
	{
		showPositiveSign = show;
	}
}
