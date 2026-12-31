# Script de ejemplo compilado con C.A.P.I.T.A.I.N. Ubuntu Shell
export PROYECTO="C.A.P.I.T.A.I.N."
echo "=== Demo Pipeline $PROYECTO ==="
seq 1 6 | sort -r > reportes/demo_seq.txt
echo "Conteo de lineas:"
cat reportes/demo_seq.txt | wc -l
echo "Primeros 3 valores:"
cat reportes/demo_seq.txt | head -n 3
echo "=== Archivos en workspace ==="
ls -la
