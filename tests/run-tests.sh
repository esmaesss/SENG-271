#!/bin/sh
# Compiles the application together with the tests and runs both test suites.
# Usage (from the project root):  sh tests/run-tests.sh
set -e
cd "$(dirname "$0")/.."
rm -rf build/test-classes && mkdir -p build/test-classes tests/results
javac -encoding UTF-8 -d build/test-classes src/main/java/timetable/*.java tests/src/timetable/*.java
status=0
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp build/test-classes timetable.CoreTest . | tee tests/results/core-test-results.txt || status=1
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp build/test-classes timetable.UiTest . | tee tests/results/ui-test-results.txt || status=1
[ $status -eq 0 ] && echo "ALL TESTS PASSED" || { echo "SOME TESTS FAILED"; exit 1; }
