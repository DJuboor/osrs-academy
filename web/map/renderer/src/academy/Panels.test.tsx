import { act, renderHook } from "@testing-library/react";
import { togglePanel, usePanel } from "./Panels";

test("the log opens shown and the health box hidden, and a chip's choice is kept for the next visit", () => {
    const log = renderHook(() => usePanel("log")), health = renderHook(() => usePanel("health"));
    expect([log.result.current, health.result.current]).toEqual([true, false]);
    act(() => togglePanel("log"));
    act(() => togglePanel("health"));
    expect([log.result.current, health.result.current]).toEqual([false, true]);
    expect(JSON.parse(localStorage.getItem("academy.panels")!)).toEqual({ health: true, log: false });
});
