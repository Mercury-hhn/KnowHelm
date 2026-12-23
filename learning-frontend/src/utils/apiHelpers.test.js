import { describe, it, expect } from "vitest";
import {
  parseApiResponse,
  normalizeErrorMessage,
  isBusinessError,
  isAuthError,
  isServerError,
  extractPaginationInfo,
  safeParseJson,
} from "./apiHelpers";

describe("apiHelpers", () => {
  describe("parseApiResponse", () => {
    it("should parse standard API response", () => {
      const response = {
        data: {
          code: 0,
          msg: "Success",
          data: { id: 1, name: "Test" },
        },
      };

      const result = parseApiResponse(response);
      expect(result.code).toBe(0);
      expect(result.msg).toBe("Success");
      expect(result.data).toEqual({ id: 1, name: "Test" });
    });

    it("should handle non-standard response", () => {
      const response = {
        status: 200,
        statusText: "OK",
        data: { result: "success" },
      };

      const result = parseApiResponse(response);
      expect(result.code).toBe(200);
      expect(result.data).toEqual({ result: "success" });
    });

    it("should use default status when code is missing", () => {
      const response = {
        data: { msg: "Error" },
      };

      const result = parseApiResponse(response, 500);
      expect(result.code).toBe(500);
    });

    it("should throw error for invalid response", () => {
      expect(() => parseApiResponse(null)).toThrow("Invalid response object");
    });
  });

  describe("normalizeErrorMessage", () => {
    it("should extract message from Axios error", () => {
      const error = {
        response: {
          data: { msg: "API Error" },
        },
      };

      expect(normalizeErrorMessage(error)).toBe("API Error");
    });

    it("should use error.message as fallback", () => {
      const error = new Error("Something went wrong");
      expect(normalizeErrorMessage(error)).toBe("Something went wrong");
    });

    it("should handle network errors", () => {
      const error = { code: "ERR_NETWORK" };
      expect(normalizeErrorMessage(error)).toBe("网络连接失败，请检查网络");
    });

    it("should handle timeout errors", () => {
      const error = { code: "ECONNABORTED" };
      expect(normalizeErrorMessage(error)).toBe("请求超时，请检查网络连接");
    });

    it("should return fallback message for unknown errors", () => {
      expect(normalizeErrorMessage({})).toBe("操作失败，请稍后重试");
      expect(normalizeErrorMessage(null, "Custom fallback")).toBe(
        "Custom fallback",
      );
    });
  });

  describe("isBusinessError", () => {
    it("should return true for 4xx errors", () => {
      expect(isBusinessError({ response: { status: 400 } })).toBe(true);
      expect(isBusinessError({ response: { status: 404 } })).toBe(true);
      expect(isBusinessError({ response: { status: 422 } })).toBe(true);
    });

    it("should return false for 5xx errors", () => {
      expect(isBusinessError({ response: { status: 500 } })).toBe(false);
      expect(isBusinessError({ response: { status: 503 } })).toBe(false);
    });

    it("should return false for undefined status", () => {
      expect(isBusinessError({})).toBe(false);
    });
  });

  describe("isAuthError", () => {
    it("should return true for 401 and 403", () => {
      expect(isAuthError({ response: { status: 401 } })).toBe(true);
      expect(isAuthError({ response: { status: 403 } })).toBe(true);
    });

    it("should return false for other statuses", () => {
      expect(isAuthError({ response: { status: 404 } })).toBe(false);
      expect(isAuthError({ response: { status: 500 } })).toBe(false);
    });
  });

  describe("isServerError", () => {
    it("should return true for 5xx errors", () => {
      expect(isServerError({ response: { status: 500 } })).toBe(true);
      expect(isServerError({ response: { status: 502 } })).toBe(true);
      expect(isServerError({ response: { status: 503 } })).toBe(true);
    });

    it("should return false for other statuses", () => {
      expect(isServerError({ response: { status: 400 } })).toBe(false);
      expect(isServerError({ response: { status: 401 } })).toBe(false);
    });
  });

  describe("extractPaginationInfo", () => {
    it("should extract standard pagination format", () => {
      const data = {
        current: 2,
        size: 20,
        total: 100,
        records: [{ id: 1 }, { id: 2 }],
      };

      const result = extractPaginationInfo(data);
      expect(result).toEqual({
        page: 2,
        size: 20,
        total: 100,
        records: [{ id: 1 }, { id: 2 }],
      });
    });

    it("should handle alternative pagination format", () => {
      const data = {
        page: 3,
        pageSize: 15,
        total: 50,
        list: [{ id: 3 }],
      };

      const result = extractPaginationInfo(data);
      expect(result).toEqual({
        page: 3,
        size: 15,
        total: 50,
        records: [{ id: 3 }],
      });
    });

    it("should return defaults for null data", () => {
      const result = extractPaginationInfo(null);
      expect(result).toEqual({
        page: 1,
        size: 10,
        total: 0,
        records: [],
      });
    });

    it("never reports a total below the records already displayed", () => {
      const records = Array.from({ length: 16 }, (_, index) => ({
        id: index + 1,
      }));

      expect(extractPaginationInfo({ records, total: 0 })).toMatchObject({
        total: 16,
        records,
      });
    });
  });

  describe("safeParseJson", () => {
    it("should parse valid JSON", () => {
      const result = safeParseJson('{"name":"test","value":123}');
      expect(result).toEqual({ name: "test", value: 123 });
    });

    it("should return null for invalid JSON", () => {
      expect(safeParseJson("{invalid json}")).toBeNull();
      expect(safeParseJson("not json at all")).toBeNull();
    });

    it("should return null for non-string input", () => {
      expect(safeParseJson(null)).toBeNull();
      expect(safeParseJson(undefined)).toBeNull();
      expect(safeParseJson(123)).toBeNull();
    });

    it("should handle empty string", () => {
      expect(safeParseJson("")).toBeNull();
    });
  });
});
