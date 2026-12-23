import { describe, expect, it } from "vitest";
import {
  buildAiFunnelOption,
  buildClassHeatmapOption,
  buildReportTrendOption,
} from "../teacherReport";

const sanitize = (value) => {
  if (Array.isArray(value)) {
    return value.map(sanitize);
  }
  if (value && typeof value === "object") {
    return Object.fromEntries(
      Object.entries(value).map(([key, val]) => [key, sanitize(val)]),
    );
  }
  return typeof value === "function" ? "[Function]" : value;
};

describe("teacherReport utils", () => {
  it("builds trend option snapshot", () => {
    const option = buildReportTrendOption({
      dates: ["2025-01-01", "2025-01-02"],
      submissions: [3, 5],
      graded: [2, 4],
      activities: [1, 0],
      studySeconds: [3600, 5400],
    });
    expect(sanitize(option)).toMatchInlineSnapshot(`
      {
        "color": [
          "#2563eb",
          "#16a34a",
          "#f97316",
          "#8b5cf6",
        ],
        "grid": {
          "bottom": 36,
          "left": 46,
          "right": 48,
          "top": 48,
        },
        "legend": {
          "top": 0,
        },
        "series": [
          {
            "data": [
              3,
              5,
            ],
            "name": "作业提交",
            "smooth": true,
            "type": "line",
          },
          {
            "data": [
              2,
              4,
            ],
            "name": "已批改",
            "smooth": true,
            "type": "line",
          },
          {
            "barWidth": 16,
            "data": [
              1,
              0,
            ],
            "itemStyle": {
              "borderRadius": [
                4,
                4,
                0,
                0,
              ],
            },
            "name": "课堂互动",
            "type": "bar",
          },
          {
            "areaStyle": {
              "opacity": 0.12,
            },
            "data": [
              1,
              1.5,
            ],
            "name": "学习时长",
            "smooth": true,
            "type": "line",
            "yAxisIndex": 1,
          },
        ],
        "tooltip": {
          "backgroundColor": "rgba(255,255,255,0.7)",
          "borderColor": "transparent",
          "extraCssText": "backdrop-filter: blur(12px); border-radius: 12px; box-shadow: 0 8px 24px rgba(0,0,0,0.08); border: 1px solid rgba(255,255,255,0.4);",
          "formatter": "[Function]",
          "textStyle": {
            "color": "#1e293b",
          },
          "trigger": "axis",
        },
        "xAxis": {
          "axisTick": {
            "alignWithLabel": true,
          },
          "data": [
            "2025-01-01",
            "2025-01-02",
          ],
          "type": "category",
        },
        "yAxis": [
          {
            "axisLabel": {
              "formatter": "{value}",
            },
            "minInterval": 1,
            "splitLine": {
              "lineStyle": {
                "color": "rgba(0,0,0,0.03)",
              },
            },
            "type": "value",
          },
          {
            "axisLabel": {
              "formatter": "{value} h",
            },
            "min": 0,
            "splitLine": {
              "show": false,
            },
            "type": "value",
          },
        ],
      }
    `);
  });

  it("builds funnel option snapshot", () => {
    const option = buildAiFunnelOption([
      { name: "Published", value: 10 },
      { name: "Submitted", value: 7 },
      { name: "Graded", value: 5 },
    ]);
    expect(sanitize(option)).toMatchInlineSnapshot(`
      {
        "color": [
          "#2563eb",
          "#22c55e",
          "#f97316",
          "#8b5cf6",
        ],
        "series": [
          {
            "bottom": 12,
            "data": [
              {
                "name": "Published",
                "value": 10,
              },
              {
                "name": "Submitted",
                "value": 7,
              },
              {
                "name": "Graded",
                "value": 5,
              },
            ],
            "gap": 6,
            "itemStyle": {
              "borderColor": "#fff",
              "borderWidth": 1,
            },
            "label": {
              "formatter": "{b}
      {c}",
              "position": "inside",
              "show": true,
            },
            "labelLine": {
              "show": false,
            },
            "left": "5%",
            "max": 10,
            "min": 0,
            "sort": "descending",
            "top": 24,
            "type": "funnel",
            "width": "90%",
          },
        ],
        "tooltip": {
          "backgroundColor": "rgba(255,255,255,0.7)",
          "borderColor": "transparent",
          "extraCssText": "backdrop-filter: blur(12px); border-radius: 12px; box-shadow: 0 8px 24px rgba(0,0,0,0.08); border: 1px solid rgba(255,255,255,0.4);",
          "formatter": "[Function]",
          "textStyle": {
            "color": "#1e293b",
          },
          "trigger": "item",
        },
      }
    `);
  });

  it("builds class heatmap option snapshot", () => {
    const option = buildClassHeatmapOption([
      {
        className: "Class A",
        assignments: 4,
        submissions: 30,
        activities: 12,
        completionRate: 75,
      },
      {
        className: "Class B",
        assignments: 2,
        submissions: 10,
        activities: 4,
        completionRate: 40,
      },
      {
        className: "Class C",
        assignments: 3,
        submissions: 24,
        activities: 18,
        completionRate: 88,
      },
    ]);
    expect(sanitize(option)).toMatchInlineSnapshot(`
      {
        "grid": {
          "bottom": 12,
          "left": 120,
          "right": 30,
          "top": 40,
        },
        "series": [
          {
            "data": [
              [
                0,
                0,
                3,
              ],
              [
                1,
                0,
                24,
              ],
              [
                2,
                0,
                18,
              ],
              [
                3,
                0,
                88,
              ],
              [
                0,
                1,
                4,
              ],
              [
                1,
                1,
                30,
              ],
              [
                2,
                1,
                12,
              ],
              [
                3,
                1,
                75,
              ],
              [
                0,
                2,
                2,
              ],
              [
                1,
                2,
                10,
              ],
              [
                2,
                2,
                4,
              ],
              [
                3,
                2,
                40,
              ],
            ],
            "emphasis": {
              "itemStyle": {
                "shadowBlur": 10,
                "shadowColor": "rgba(0, 0, 0, 0.25)",
              },
            },
            "label": {
              "show": false,
            },
            "name": "class-heatmap",
            "type": "heatmap",
          },
        ],
        "tooltip": {
          "backgroundColor": "rgba(255,255,255,0.7)",
          "borderColor": "transparent",
          "extraCssText": "backdrop-filter: blur(12px); border-radius: 12px; box-shadow: 0 8px 24px rgba(0,0,0,0.08); border: 1px solid rgba(255,255,255,0.4);",
          "formatter": "[Function]",
          "position": "top",
          "textStyle": {
            "color": "#1e293b",
          },
        },
        "visualMap": {
          "bottom": 0,
          "calculable": false,
          "inRange": {
            "color": [
              "#f8fafc",
              "#60a5fa",
              "#1d4ed8",
            ],
          },
          "left": "center",
          "max": 88,
          "min": 0,
          "orient": "horizontal",
        },
        "xAxis": {
          "data": [
            "发布作业",
            "提交次数",
            "课堂互动",
            "完成率(%)",
          ],
          "splitArea": {
            "show": true,
          },
          "type": "category",
        },
        "yAxis": {
          "data": [
            "Class C",
            "Class A",
            "Class B",
          ],
          "splitArea": {
            "show": true,
          },
          "type": "category",
        },
      }
    `);
  });
});
