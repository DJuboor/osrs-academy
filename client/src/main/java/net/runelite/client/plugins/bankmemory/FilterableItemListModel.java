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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.swing.ListModel;
import javax.swing.event.ListDataEvent;
import javax.swing.event.ListDataListener;

/** The items whose names hold the search's text. */
class FilterableItemListModel implements ListModel<ItemListEntry>
{
	private final List<ListDataListener> listeners = new ArrayList<>();
	private List<ItemListEntry> contents = List.of();
	private List<ItemListEntry> shown = List.of();
	private String filter = "";

	void setListContents(List<ItemListEntry> contents)
	{
		this.contents = contents;
		filter();
	}

	void applyFilter(String text)
	{
		String lower = text.toLowerCase(Locale.ROOT);
		if (!lower.equals(filter))
		{
			filter = lower;
			filter();
		}
	}

	private void filter()
	{
		shown = filtered(contents, filter);
		ListDataEvent event = new ListDataEvent(this, ListDataEvent.CONTENTS_CHANGED, 0, Math.max(0, shown.size() - 1));
		for (ListDataListener l : new ArrayList<>(listeners))
		{
			l.contentsChanged(event);
		}
	}

	/** The entries whose names hold [text], in lower case. */
	static List<ItemListEntry> filtered(List<ItemListEntry> entries, String text)
	{
		if (text.isEmpty())
		{
			return entries;
		}
		List<ItemListEntry> found = new ArrayList<>();
		for (ItemListEntry e : entries)
		{
			if (e.getItemName().toLowerCase(Locale.ROOT).contains(text))
			{
				found.add(e);
			}
		}
		return found;
	}

	@Override
	public int getSize()
	{
		return shown.size();
	}

	@Override
	public ItemListEntry getElementAt(int index)
	{
		return shown.get(index);
	}

	@Override
	public void addListDataListener(ListDataListener l)
	{
		listeners.add(l);
	}

	@Override
	public void removeListDataListener(ListDataListener l)
	{
		listeners.remove(l);
	}
}
