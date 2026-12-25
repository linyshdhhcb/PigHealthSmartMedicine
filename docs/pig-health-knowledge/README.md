# 牧知生猪健康 RAG 资料库（第 01 批）

收集日期：2026-12-25。面向毕业设计的本地候选语料，尚未专业审核、发布或写入业务数据库。

- 官方公开来源尝试：97 条；实际取得 64 份源资料（其中有重复或待核）。
- 经文件可读性、校验和和去重检查后，RAG 候选 58 份，包括从政府公报按原页提取的 4 份；失败 33 条、隔离 8 份、重复 2 份。
- 原始 HTML 55 份、原始 PDF 9 份；候选文本统计约 254,316 字符（含中英文、空格，非 token 数）。

| 类别 | 可复核候选 |
|---|---:|
| 疾病与防控 | 15 |
| 生物安全 | 6 |
| 免疫与检疫 | 5 |
| 兽药合规与风险 | 7 |
| 饲养管理 | 7 |
| 法规、档案及无害化处理 | 8 |
| 国际参考（英文） | 10 |

## 文件结构

- `rag-candidates/`：UTF-8 Markdown 或原始 PDF，单文件不超过 8 MiB，可作为系统入库审核的输入。
- `originals/`：原始官网 HTML，保留审计证据；只做离线解析，不执行网页脚本。
- `review-hold/`：草案、重复、历史/不明确版本及公报合集（原件保留），不要直接入库。
- `manifest.csv` / `manifest.json`：所有尝试、真实来源、最后下载 URL、标题、SHA-256、可读文本、失败原因、适用性与源页映射。
- `rag-review-list.csv`：仅候选资料，需逐份审核。`quality-summary.json`：可再现计数。

## RAG 审核规则

1. 候选仅表示原件可读、来源可追踪，不保证现行有效、医学正确或已经批准入库。每份资料根据发布机关、正文日期、版本、生效/废止状态和适用猪群/地区复核；官方法律政策优先于地方科普，历史指南只用于明确历史问题。
2. 对疫病诊断与药物选择，不把科普、历史文件、国际资料或模型生成内容当作处方依据；本系统应提供来源、时间、适用条件和不确定性，需要兽医专业确认，不能自动签发处置用药。
3. 国际资料为英文补充参考，不能替代中国现行法规、批准兽药标签和当地防疫要求。不要将地区性政策通用化。
4. 同年度转载及重复法规不重复入库；历史版本必须独立标记，避免误混在当前检索默认范围。
5. MD 是从官方网页正文提取的文本，不是模型编写或总结。政府公报派生文件记录原始 PDF 物理页码（从 1 开始），原件在隔离区可回查。
6. 原始文件、候选与隔离目录默认 Git 忽略，不向公开仓库再次分发第三方原件；如需发布数据集须逐来源确认许可。
7. 下载失败未保存为语料，无验证码破解、TLS 绕过或付费资源。后续补库优先使用政府官网可访问的标准正本、兽药批准文号及说明书，并由专业人员核对药品条目。

## 精选来源

- [国家动物疫病免疫技术指南（2026）](https://nynct.hlj.gov.cn/nynct/c115397/202601/c00_31907382.shtml)
- [生猪产地检疫规程所在农业农村部公报（2023）](https://www.moa.gov.cn/nybgb/2023/202304/202305/P020230517358798606692.pdf)
- [第250号公告所在农业农村部公报（2020）](https://www.moa.gov.cn/nybgb/2020/202002/202004/P020220927721508325053.pdf)
- [春季生猪常见疫病防控技术指南](https://xmsyj.moa.gov.cn/zcjd/202103/t20210304_6362923.htm)
- [中小规模猪场非洲猪瘟防控技术指南](https://nynct.fujian.gov.cn/ztzl/fzzwfk/fkzs/202310/t20231017_6274202.htm)
- [WOAH 猪繁殖与呼吸综合征](https://www.woah.org/en/disease/porcine-reproductive-and-respiratory-syndrome/)

详细来源与状态见 `manifest.csv`。

## 第 02 批：论文及电子手册（正文全文）

- 学术论文：选定 30 篇公开获取综述／研究，实际取得 29 篇独立全文；29 篇拥有 NIH NLM PMC 发布版本原始 PDF（493 页），候选 27 篇，隔离 2 篇；失败 1 篇。
- 使用 Europe PMC 官方开放获取正文 XML，以及 NCBI 官方 PMC AWS 开放数据中按 PMCID/DOI/版本定位的单篇 PDF，不请求付费、补充材料或附件、整期刊物；核对 PDF 的官方 MD5 和本地 SHA-256。
- 电子手册：从 FAO 和政府公开站点实际下载 9 本（共 511 页），可用于本地非商业研究并进入复核候选 6 本、授权不清晰暂隔离 3 本。
- 正文 XML 源文件与原始论文 PDF 并存，仅选择一种表示进入 `rag-candidates/08-peer-reviewed-papers/`，避免检索重复。PDF-only 论文已标注；`originals/08-peer-reviewed-papers/pdf/` 中保留其他原始 PDF。手册在 `rag-candidates/09-open-books-handbooks/` 或 `review-hold/09-open-books-handbooks/`。
- 不将许可为禁止演绎（ND）的论文转换为入库文本，仅保留可合法获取的原件供个人研究；商业使用或公开再分发必须核实各自许可。对 FAO 非商业许可应保留来源和著作权致谢。
- 学术资料只提供证据与研究背景，不能代替当前中国养殖/兽药法规和执业兽医决策。

| 合计（两批） | 数量 |
|---|---:|
| 独立源资料成功获取（含待核/镜像） | 102 |
| RAG 候选（不含重复 PDF、未审核） | 91 |
| 论文候选 | 27 |
| 电子手册候选 | 6 |

完整索引：`all-sources-manifest.csv`（全部来源）、`literature-manifest.csv`（DOI/PMCID/许可/正文及PDF路径）、`paper-pdf-manifest.csv`（PDF版本与校验和）、`rag-review-list.csv`（两批仅候选）、`quality-summary-all.json`（汇总验收）。

权威数据入口：[Europe PMC](https://europepmc.org/)、[PMC 开放数据官方文档](https://pmc.ncbi.nlm.nih.gov/tools/pmcaws/)、[FAO Open Knowledge](https://openknowledge.fao.org/)。

## GitHub 提交版资料

[可公开提交的资料包](github-ready/README.md)内含 46 份实际附件（29 篇论文 PDF、6 本手册、11 份官方法规/行政文件正文），按原许可分目录。`github-ready/PUBLIC-MANIFEST.csv` 与 `THIRD-PARTY-NOTICES.md`逐项记录授权、署名与文件校验。`github-ready/SOURCE-INDEX.csv`提供其余资料官方链接，不公开复制许可未明确的原件。本机 91 份 RAG 候选与完整原件仍保留，详细本机清单及未获公开许可的材料不提交 Git。GitHub 版不继承代码 MIT 许可；非商业/禁止改编文献需遵循其原许可。所有资料仍须专业审核方可入库或发布。

## 第 03 批扩充结果

新获取 66 份可公开再分发附件，其中 53 篇原版论文、8 本FAO手册、5 份官方法规。累计本地可复核语料 151 份，GitHub 可提交附件 112 份。超过8MiB且允许改编的原件，另在本地生成带物理页码文本；ND版只保留原PDF。见 `quality-summary-batch3.json` 和 `github-ready/PUBLIC-MANIFEST.csv`。
