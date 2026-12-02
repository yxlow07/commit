import { describe, expect, it } from "vitest";
import { isInlineActive, plainText, toggleInline, toggleLine } from "./richtext";

// The same cases as the phone's RichTextTest, so both sides format alike.
describe("richtext", () => {
  it("strips marks for previews", () => {
    expect(plainText("# Plan")).toBe("Plan");
    expect(plainText("- buy **x")).toBe("• buy **x");
    expect(plainText("read **this** *now* ++u++ ~~s~~")).toBe("read this now u s");
    expect(plainText("C++ and C++")).toBe("C++ and C++");
    expect(plainText("***x***")).toBe("x");
  });

  it("wraps and unwraps a selection", () => {
    const on = toggleInline("read this now", 5, 9, "bold");
    expect(on).toEqual({ text: "read **this** now", start: 7, end: 11 });
    expect(isInlineActive(on.text, on.start, on.end, "bold")).toBe(true);
    expect(toggleInline(on.text, on.start, on.end, "bold")).toEqual({ text: "read this now", start: 5, end: 9 });
    expect(toggleInline("read **this** now", 5, 13, "bold")).toEqual({ text: "read this now", start: 5, end: 9 });
  });

  it("uses the word at the cursor and keeps spaces outside", () => {
    expect(toggleInline("read this now", 7, 7, "italic")).toEqual({ text: "read *this* now", start: 6, end: 10 });
    expect(toggleInline("read this now", 4, 10, "underline")).toEqual({ text: "read ++this++ now", start: 7, end: 11 });
    expect(toggleInline("a  b", 2, 2, "strike")).toEqual({ text: "a ~~~~ b", start: 4, end: 4 });
  });

  it("stacks bold and italic", () => {
    const both = toggleInline("**x**", 2, 3, "italic");
    expect(both.text).toBe("***x***");
    expect(toggleInline(both.text, both.start, both.end, "italic").text).toBe("**x**");
    expect(toggleInline(both.text, both.start, both.end, "bold").text).toBe("*x*");
    expect(isInlineActive("**x**", 2, 3, "italic")).toBe(false);
  });

  it("toggles line styles", () => {
    expect(toggleLine("plan\neggs", 1, 1, "heading")).toEqual({ text: "# plan\neggs", start: 3, end: 3 });
    expect(toggleLine("# plan\neggs", 3, 3, "heading")).toEqual({ text: "plan\neggs", start: 1, end: 1 });
    expect(toggleLine("# plan\neggs", 0, 11, "bullet").text).toBe("- plan\n- eggs");
    expect(toggleLine("- eggs", 1, 1, "bullet")).toEqual({ text: "eggs", start: 0, end: 0 });
  });
});
