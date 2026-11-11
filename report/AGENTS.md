# report/ — LaTeX report (the graded deliverable)

Vietnamese report, pdfLaTeX + `vntex`. `main.tex` only `\input`s sections. M1 submission PDF is committed as `report/main.pdf` (150 pages); builds go to `report/build/` (gitignored).

## Build

```bash
cd report
latexmk          # → build/main.pdf (.latexmkrc: pdflatex, out_dir build, bibtex)
latexmk -pvc     # rebuild on save
latexmk -C && latexmk   # clean build before submission
```

Windows with MiKTeX but no Perl: `./report/build.ps1` from the repo root (3 pdfLaTeX passes + BibTeX, fails on unstable references); `-OutputDirectory build/final` for a fresh dir. Overleaf: upload `report/` as zip, pdfLaTeX, `main.tex`.

## Layout

`config/` (`layout.tex`, `titlepage.tex` with the GitHub link, `macros.tex`), `sections/` (one file per section, `uc/UC-xx.tex`, `ref.bib`), `templates/` (ADR, use case), `diagrams/src` + `diagrams/export` (see `diagrams/README.md`), `assets/`.

## Owners (CONTEXT.md) — edit only your own section

| File | Owner |
|---|---|
| `00-members`, `01-context`, `09-design-principles` (incl. SOLID reflection), `14-implementation-testing`, `appendix` | TV1 |
| `02-functional-requirements` + `uc/` | TV2 |
| `03-non-functional-requirements`, `04-architecture-characteristics` | TV3 |
| `05-architecture-styles` | TV4 |
| `06-logical-architecture`, `11-architecture-views`, `13-issue-qr-leak` | TV5 |
| `07-physical-architecture`, `12-issue-connection-loss` | TV6 |
| `08-architecture-decisions` | TV6 (+TV4) |
| `10-traceability` | TV2 + TV3 |

Suggest changes to other people's sections by PR comment. TV1 assembles and edits the whole (T64, T67).

## Rules

- New M2 sections 11–14 come **after section 10 on purpose** so M1 section numbers (cited in issues and docs) do not change. Do not renumber.
- Unfinished work: `\todo{...}` (red in PDF); missing figure: `\placeholderfig{Name}{fig:label}`, replace with `\diagram{file}{Caption}{fig:label}{0.9}` keeping the label.
- `\showtodostrue` is currently on in `config/macros.tex`; it **must be `\showtodosfalse` before submission**, and remaining `\placeholderfig` and todo-only subsections removed (T67).
- Add shared macros only to `config/macros.tex`, never inside a section file.
- Labels: `fig:`, `tab:`, `sec:`; ADRs via the `adr` environment, use cases via `\usecase` / `usecasespec`; references in `sections/ref.bib` with `\cite`.
- Component names must match TV5's component table. Diagram files are named `<section>-<name>`; commit source and export.
- Language: Vietnamese, keep English technical terms.

Tasks: T51–T63 (issues #53–#65), assembly/submission T64–T69 (#66–#71).
