import { afterEach, describe, expect, it } from "vitest";
import { createApp, h, nextTick, reactive } from "vue";
import Icon from "./Icon.vue";
let app, host;
const mount = (props) => {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp({ render: () => h(Icon, props) });
  app.mount(host);
};
afterEach(() => {
  app?.unmount();
  host?.remove();
});
describe("common Icon without JSX tooling", () => {
  it.each([
    ["home", 2],
    ["book", 2],
    ["fileText", 5],
    ["messageCircle", 1],
    ["folder", 1],
    ["calendar", 4],
  ])("renders %s as native SVG geometry", (name, count) => {
    mount({ name, size: 20 });
    const svg = host.querySelector("svg");
    expect(svg.getAttribute("viewBox")).toBe("0 0 24 24");
    expect(svg.getAttribute("width")).toBe("20");
    expect(svg.getAttribute("height")).toBe("20");
    expect(svg.classList.contains("icon--" + name)).toBe(true);
    const shapes = [...svg.children];
    expect(shapes).toHaveLength(count);
    expect(
      shapes.every(
        (el) =>
          el.namespaceURI === "http://www.w3.org/2000/svg" &&
          el.getAttribute("stroke") === "currentColor",
      ),
    ).toBe(true);
  });
  it("unknown name keeps the home fallback and reactive props still select a different icon", async () => {
    const props = reactive({ name: "missing", size: 18 });
    mount(props);
    expect(host.querySelector("polyline").getAttribute("points")).toBe(
      "9 22 9 12 15 12 15 22",
    );
    props.name = "calendar";
    props.size = "32";
    await nextTick();
    expect(host.querySelector("rect")).not.toBeNull();
    expect(host.querySelector("svg").getAttribute("width")).toBe("32");
    expect(host.querySelector("svg").classList.contains("icon--calendar")).toBe(
      true,
    );
  });
});
