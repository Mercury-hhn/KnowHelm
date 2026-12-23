// The quiz player stores objective answers as letters, not option text or indexes.
export function generatedQuizQuestions(items, invalidQuestion) {
  return items.map((item, index) => {
    const invalid = () => {
      throw new Error(invalidQuestion(index + 1));
    };
    const content = String(
      item.text || item.stem || item.question || item.content || "",
    ).trim();
    const kind = String(item.type || "").toLowerCase();
    let type;
    let options = null;
    let answer = item.answer;
    if (!content) invalid();
    if (
      ["short", "text", "essay", "blank", "fill", "fill_blank"].includes(kind)
    ) {
      type = "SHORT";
      if (answer == null || String(answer).trim() === "") invalid();
      answer = Array.isArray(answer) ? answer.join("、") : String(answer);
    } else {
      const boolean = ["truefalse", "true_false", "judge", "boolean"].includes(
        kind,
      );
      const multi = [
        "multi",
        "multiple",
        "multi_choice",
        "multiple_choice",
      ].includes(kind);
      if (
        !boolean &&
        !multi &&
        !["choice", "single", "single_choice"].includes(kind)
      )
        invalid();
      type = multi ? "MULTI" : "SINGLE";
      options = Array.isArray(item.options) ? item.options.map(String) : [];
      if (boolean && options.length !== 2) options = ["正确", "错误"];
      if (options.length < 2 || options.some((option) => !option.trim()))
        invalid();
      const letter = (value) => {
        let position;
        if (
          boolean &&
          [true, false, "true", "false", "正确", "错误"].includes(value)
        ) {
          position = [true, "true", "正确"].includes(value) ? 0 : 1;
        } else if (typeof value === "number") position = value;
        else {
          const text = String(value ?? "").trim();
          const match = text.match(/^([A-Z])(?:[.、)]|$)/i);
          position = match
            ? match[1].toUpperCase().charCodeAt(0) - 65
            : options.indexOf(text);
        }
        if (
          !Number.isInteger(position) ||
          position < 0 ||
          position >= options.length
        )
          invalid();
        return String.fromCharCode(65 + position);
      };
      if (multi) {
        if (!Array.isArray(answer) || answer.length === 0) invalid();
        answer = answer.map(letter);
        if (new Set(answer).size !== answer.length) invalid();
      } else answer = letter(answer);
    }
    return {
      type,
      content,
      options,
      answer: JSON.stringify(answer),
      score: 10,
    };
  });
}
