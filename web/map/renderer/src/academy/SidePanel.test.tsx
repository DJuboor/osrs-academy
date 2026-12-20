import { render } from "@testing-library/react";

import { SidePanel } from "./SidePanel";

test("The skills tab includes Dungeoneering and counts base levels while showing current resources", () => {
    const skills = {
        Dungeoneering: { level: 120 },
        Ranged: { level: 99, boosted: 112 },
        Hitpoints: { level: 86, boosted: 86 },
        Prayer: { level: 92, boosted: 92 },
    };
    const { container, getByAltText } = render(
        <SidePanel inline="skills" note="" d={{ skills, hp: [77, 86], prayer: [12, 92] }} />,
    );
    const cells = container.querySelectorAll(".sp-skill");
    expect(cells).toHaveLength(25);
    expect(getByAltText("Dungeoneering").parentElement).toBe(cells[24]);
    expect(container.querySelector(".sp-total")?.textContent).toBe("Total level: 397");
    for (const [name, current, base] of [["Hitpoints", "77", "86"], ["Prayer", "12", "92"], ["Ranged", "112", "99"]]) {
        const values = getByAltText(name).parentElement!.querySelectorAll("span");
        expect(Array.from(values, v => v.textContent)).toEqual([current, base]);
    }
});
