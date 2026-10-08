# latexmk config — chạy `latexmk` trong thư mục report/
@default_files = ('main.tex');
$pdf_mode = 1;                 # pdflatex
$out_dir  = 'build';
$bibtex_use = 2;
$pdflatex = 'pdflatex -interaction=nonstopmode -file-line-error -synctex=1 %O %S';
ensure_path('BIBINPUTS', '..');
