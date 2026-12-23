#!/usr/bin/env python3
import argparse
import json
import sys
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime
from pathlib import Path


TEACHER_ACCOUNT = "teacher_demo"
TEACHER_PASSWORD = "Teacher#12345"
STUDENT_ACCOUNT = "student_demo"
STUDENT_PASSWORD = "Student#12345"


KG_SAMPLES = [
    {
        "id": "kg-ai-definition",
        "courseId": 5,
        "source": "document_chunk",
        "title": "AI 定义与发展阶段",
        "content": "人工智能导论课程讲义：第一部分介绍 AI 的定义、发展阶段与常见应用。",
        "expectedEntities": ["人工智能", "发展阶段", "常见应用"],
        "forbiddenEntities": ["课程讲义", "第一部分"],
    },
    {
        "id": "kg-ml-dl-diff",
        "courseId": 5,
        "source": "document_chunk",
        "title": "机器学习与深度学习差异",
        "content": "第二部分聚焦机器学习与深度学习的差异，并引入知识图谱案例。",
        "expectedEntities": ["机器学习", "深度学习", "知识图谱"],
        "forbiddenEntities": ["第二部分", "案例"],
    },
    {
        "id": "kg-supervised-note",
        "courseId": 5,
        "source": "qa_chunk",
        "title": "监督学习与非监督学习",
        "content": "监督学习依赖标签，非监督学习负责发现潜在结构。",
        "expectedEntities": ["监督学习", "非监督学习", "标签"],
        "forbiddenEntities": ["潜在结构"],
    },
    {
        "id": "kg-podcast-note",
        "courseId": 5,
        "source": "document_chunk",
        "title": "播客复习场景",
        "content": "播客适合在通勤时复习课程重点，尤其适合概念回顾。",
        "expectedEntities": ["播客", "课程重点", "概念回顾"],
        "forbiddenEntities": ["通勤时"],
    },
    {
        "id": "kg-feature-engineering",
        "courseId": 3,
        "source": "document_chunk",
        "title": "特征工程实验基础",
        "content": "特征工程实验讲义：标准化、缺失值处理与特征筛选是实验基础。",
        "expectedEntities": ["标准化", "缺失值处理", "特征筛选"],
        "forbiddenEntities": ["实验讲义", "实验基础"],
    },
    {
        "id": "kg-metrics",
        "courseId": 3,
        "source": "document_chunk",
        "title": "模型评估指标",
        "content": "模型评估需要结合交叉验证、精确率、召回率和 F1 指标。",
        "expectedEntities": ["模型评估", "交叉验证", "精确率", "召回率", "F1 指标"],
        "forbiddenEntities": [],
    },
]


RAG_REBUILD_GROUPS = [
    {
        "source": "audit-course5-document",
        "courseId": 5,
        "visibility": "course",
        "ownerId": None,
        "contents": [
            "AI 的定义强调让机器表现出类似人类智能的能力。",
            "人工智能导论课程讲义：第一部分介绍 AI 的定义、发展阶段与常见应用。",
            "第二部分聚焦机器学习与深度学习的差异，并引入知识图谱案例。",
            "机器学习与深度学习在表示学习能力上存在明显差异。",
        ],
    },
    {
        "source": "audit-course5-note",
        "courseId": 5,
        "visibility": "private",
        "ownerId": 3,
        "contents": [
            "监督学习依赖标签，非监督学习负责发现潜在结构。",
            "播客适合用来做章节复盘，但仍需要回看图表与公式。",
            "播客适合在通勤时复习课程重点，尤其适合概念回顾。",
        ],
    },
    {
        "source": "audit-course3-document",
        "courseId": 3,
        "visibility": "course",
        "ownerId": None,
        "contents": [
            "特征工程实验讲义：标准化、缺失值处理与特征筛选是实验基础。",
            "特征工程实验中需要先统一量纲，再对模型进行对比。",
            "模型评估需要结合交叉验证、精确率、召回率和 F1 指标。",
            "模型评估时应结合交叉验证与多种指标共同判断。",
        ],
    },
]


RAG_QUERIES = [
    {
        "id": "rag-ai-definition",
        "courseId": 5,
        "query": "AI 的定义是什么？",
        "expectedSubstrings": ["类似人类智能", "AI 的定义", "人工智能导论课程讲义"],
        "notes": "应命中 AI 定义与常见应用讲义。",
    },
    {
        "id": "rag-ml-dl-diff",
        "courseId": 5,
        "query": "机器学习与深度学习有什么差异？",
        "expectedSubstrings": ["机器学习与深度学习", "表示学习能力", "知识图谱案例"],
        "notes": "应先返回差异对比，而不是泛泛的 AI 定义。",
    },
    {
        "id": "rag-supervised-unsupervised",
        "courseId": 5,
        "query": "监督学习和非监督学习有什么区别？",
        "expectedSubstrings": ["监督学习依赖标签", "非监督学习负责发现潜在结构"],
        "notes": "应能命中私有复习笔记内容。",
    },
    {
        "id": "rag-podcast-review",
        "courseId": 5,
        "query": "播客适合在什么场景下复习课程？",
        "expectedSubstrings": ["播客适合", "章节复盘", "概念回顾"],
        "notes": "查询中含“播客”时不应被 AI 定义类文本挤到前面。",
    },
    {
        "id": "rag-feature-engineering",
        "courseId": 3,
        "query": "特征工程实验首先要做什么？",
        "expectedSubstrings": ["标准化", "缺失值处理", "特征筛选", "统一量纲"],
        "notes": "应返回实验基础与统一量纲。",
    },
    {
        "id": "rag-model-eval",
        "courseId": 3,
        "query": "模型评估时应该结合哪些指标？",
        "expectedSubstrings": ["交叉验证", "精确率", "召回率", "F1 指标", "多种指标共同判断"],
        "notes": "应返回指标型语料。",
    },
    {
        "id": "rag-hard-negative-db",
        "courseId": 6,
        "query": "数据库事务隔离与推荐系统有什么关系？",
        "expectedSubstrings": [],
        "notes": "缺语料 hard-negative，不应强行召回 AI 课程内容。",
    },
    {
        "id": "rag-hard-negative-vue",
        "courseId": 7,
        "query": "Vue 3 中 UI pattern 的关系是什么？",
        "expectedSubstrings": [],
        "notes": "跨域 hard-negative，不应误召回 AI 或机器学习语料。",
    },
]


def request_json(method, url, payload=None, token=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    data = None if payload is None else json.dumps(payload, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=120) as resp:
            body = resp.read().decode("utf-8")
            return json.loads(body)
    except urllib.error.HTTPError as exc:
        body = exc.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"{method} {url} -> HTTP {exc.code}: {body}") from exc


def login(base_url, account, password):
    payload = {"account": account, "password": password}
    data = request_json("POST", f"{base_url}/api/auth/password/login", payload)
    if data.get("code") != 0:
        raise RuntimeError(f"login failed for {account}: {data.get('msg')}")
    return data["data"]["accessToken"]


def post_with_token(base_url, path, token, payload):
    data = request_json("POST", f"{base_url}{path}", payload, token=token)
    if data.get("code") != 0:
        raise RuntimeError(f"{path} failed: {data.get('msg')}")
    return data["data"]


def get_with_token(base_url, path, token, params):
    query = urllib.parse.urlencode(params)
    data = request_json("GET", f"{base_url}{path}?{query}", token=token)
    if data.get("code") != 0:
        raise RuntimeError(f"{path} failed: {data.get('msg')}")
    return data["data"]


def normalize_name_set(entities):
    values = []
    for item in entities:
        name = (item or {}).get("name") or ""
        if name:
            values.append(name.strip())
    return values


def evaluate_kg(sample, entities):
    names = normalize_name_set(entities)
    hits = [term for term in sample["expectedEntities"] if any(term in name or name in term for name in names)]
    false_positives = [
        name for name in names
        if any(bad == name or bad in name or name in bad for bad in sample["forbiddenEntities"])
    ]
    misses = [term for term in sample["expectedEntities"] if term not in hits]
    return {
        "hits": hits,
        "misses": misses,
        "falsePositives": false_positives,
        "hitCount": len(hits),
    }


def evaluate_rag(sample, chunks):
    contents = [((chunk or {}).get("content") or "").strip() for chunk in chunks]
    expected = sample["expectedSubstrings"]
    matched = [term for term in expected if any(term in content for content in contents)]
    top1 = contents[0] if contents else ""
    top3_hit = bool(matched)
    top1_hit = any(term in top1 for term in expected) if expected else (len(contents) == 0)
    likely_false_positives = []
    if not expected:
        likely_false_positives = contents[:3]
    elif contents and not top1_hit:
        likely_false_positives.append(top1)
    misses = [] if not expected else [term for term in expected if term not in matched]
    return {
        "matched": matched,
        "misses": misses,
        "top1Hit": top1_hit,
        "top3Hit": top3_hit,
        "likelyFalsePositives": likely_false_positives,
    }


def render_markdown(path, raw):
    lines = []
    lines.append("# 真实课程内容 KG / RAG 审计")
    lines.append("")
    lines.append(f"- 生成时间：{raw['generatedAt']}")
    lines.append(f"- 基准实例：`{raw['baseUrl']}`")
    lines.append("- 样本来源：课程 5《人工智能导论》、课程 3《机器学习基础》；课程 6/7 用作 hard-negative。")
    lines.append("- 说明：本轮先对隔离实例重建课程 3/5 的真实 embedding，再做知识图谱抽取与 RAG 搜索。")
    lines.append("")
    lines.append("## 知识图谱抽取")
    lines.append("")
    for item in raw["kgSamples"]:
        lines.append(f"### {item['id']} {item['title']}")
        lines.append("")
        lines.append(f"- 课程：`{item['courseId']}`")
        lines.append(f"- 原文：{item['content']}")
        if item.get("error"):
            lines.append(f"- 错误：{item['error']}")
            lines.append("")
            continue
        lines.append(f"- 命中：{', '.join(item['evaluation']['hits']) or '无'}")
        lines.append(f"- 漏抽：{', '.join(item['evaluation']['misses']) or '无'}")
        lines.append(f"- 误报：{', '.join(item['evaluation']['falsePositives']) or '无'}")
        lines.append(f"- 实体：{', '.join(item['entityNames']) or '无'}")
        relation_summary = [f"{r.get('sourceName')} -{r.get('relationType')}-> {r.get('targetName')}" for r in item["relations"]]
        lines.append(f"- 关系：{'; '.join(relation_summary) or '无'}")
        lines.append("")
    lines.append("## RAG 搜索")
    lines.append("")
    for item in raw["ragQueries"]:
        lines.append(f"### {item['id']} {item['query']}")
        lines.append("")
        lines.append(f"- 课程：`{item['courseId']}`")
        lines.append(f"- 预期：{item['notes']}")
        if item.get("error"):
            lines.append(f"- 错误：{item['error']}")
            lines.append("")
            continue
        lines.append(f"- Top1 命中：`{item['evaluation']['top1Hit']}`")
        lines.append(f"- Top3 命中：`{item['evaluation']['top3Hit']}`")
        lines.append(f"- 漏召回：{', '.join(item['evaluation']['misses']) or '无'}")
        lines.append(f"- 可疑误报：{'; '.join(item['evaluation']['likelyFalsePositives']) or '无'}")
        for idx, chunk in enumerate(item["results"][:3], start=1):
            lines.append(
                f"- Top{idx}：course={chunk.get('courseId')} distance={chunk.get('distance')} source={chunk.get('source')} content={chunk.get('content')}"
            )
        if not item["results"]:
            lines.append("- TopK：无返回")
        lines.append("")
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description="Run real-content KG/RAG audit against the backend HTTP API.")
    parser.add_argument("--base-url", default="http://127.0.0.1:18080")
    parser.add_argument("--out-dir", default="/mnt/d/biyesheji/xuexitong/docs/audit")
    args = parser.parse_args()

    base_url = args.base_url.rstrip("/")
    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    teacher_token = login(base_url, TEACHER_ACCOUNT, TEACHER_PASSWORD)
    student_token = login(base_url, STUDENT_ACCOUNT, STUDENT_PASSWORD)

    purge_targets = [
        {"source": None, "courseId": 5, "classId": None, "ownerId": None},
        {"source": None, "courseId": 3, "classId": None, "ownerId": None},
    ]
    purge_results = []
    for target in purge_targets:
        deleted = post_with_token(base_url, "/api/rag/purge", teacher_token, target)
        purge_results.append({"target": target, "result": deleted})

    ingest_results = []
    for group in RAG_REBUILD_GROUPS:
        payload = {
            "source": group["source"],
            "ownerId": group["ownerId"],
            "courseId": group["courseId"],
            "classId": None,
            "visibility": group["visibility"],
            "contents": group["contents"],
        }
        result = post_with_token(base_url, "/api/rag/ingest", teacher_token, payload)
        ingest_results.append({"payload": payload, "result": result})

    kg_results = []
    for sample in KG_SAMPLES:
        try:
            extract = post_with_token(
                base_url,
                "/api/knowledge-graph/extract",
                teacher_token,
                {"courseId": sample["courseId"], "content": sample["content"]},
            )
            entities = extract.get("entities") or []
            relations = extract.get("relations") or []
            evaluation = evaluate_kg(sample, entities)
            relation_views = [
                {
                    "sourceName": item.get("sourceName") or item.get("source"),
                    "targetName": item.get("targetName") or item.get("target"),
                    "relationType": item.get("relationType") or item.get("type"),
                    "strength": item.get("strength"),
                }
                for item in relations
            ]
            kg_results.append(
                {
                    **sample,
                    "entityNames": normalize_name_set(entities),
                    "relations": relation_views,
                    "mock": extract.get("mock"),
                    "message": extract.get("message"),
                    "evaluation": evaluation,
                    "error": None,
                }
            )
        except Exception as exc:
            kg_results.append(
                {
                    **sample,
                    "entityNames": [],
                    "relations": [],
                    "mock": None,
                    "message": None,
                    "evaluation": {"hits": [], "misses": sample["expectedEntities"], "falsePositives": [], "hitCount": 0},
                    "error": str(exc),
                }
            )

    rag_results = []
    for sample in RAG_QUERIES:
        token = student_token if sample["courseId"] in (3, 5) else teacher_token
        try:
            results = get_with_token(
                base_url,
                "/api/rag/search",
                token,
                {"query": sample["query"], "courseId": sample["courseId"], "limit": 5},
            )
            evaluation = evaluate_rag(sample, results)
            rag_results.append({**sample, "results": results, "evaluation": evaluation, "error": None})
        except Exception as exc:
            rag_results.append(
                {
                    **sample,
                    "results": [],
                    "evaluation": {"matched": [], "misses": sample["expectedSubstrings"], "top1Hit": False, "top3Hit": False, "likelyFalsePositives": []},
                    "error": str(exc),
                }
            )

    payload = {
        "generatedAt": datetime.now().isoformat(timespec="seconds"),
        "baseUrl": base_url,
        "purgeResults": purge_results,
        "ingestResults": ingest_results,
        "kgSamples": kg_results,
        "ragQueries": rag_results,
    }

    timestamp = datetime.now().strftime("%Y%m%d-%H%M%S")
    json_path = out_dir / f"real-content-audit-{timestamp}.json"
    md_path = out_dir / f"real-content-audit-{timestamp}.md"
    json_path.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
    render_markdown(md_path, payload)

    print(json.dumps({"json": str(json_path), "markdown": str(md_path)}, ensure_ascii=False))


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:  # pragma: no cover - script exit path
        print(str(exc), file=sys.stderr)
        sys.exit(1)
