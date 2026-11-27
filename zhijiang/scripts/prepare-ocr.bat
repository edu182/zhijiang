@echo off
setlocal
REM 从 Apache-2.0 上游拉取 RapidOCR 的 Java 实现与 PP-OCRv4 模型。
set ROOT=%~dp0..
set TMP=%ROOT%\.ocr-upstream

if exist "%TMP%" rmdir /s /q "%TMP%"
echo Pulling RapidOCR Android implementation (Apache-2.0)...
git clone --depth 1 https://github.com/hzkitty/RapidOCR4j-Android.git "%TMP%"
if errorlevel 1 exit /b 1

mkdir "%ROOT%\ocrlib\src\main\java" 2>nul
mkdir "%ROOT%\ocrlib\src\main\assets" 2>nul
xcopy /e /y /i "%TMP%\OcrLibrary\src\main\java\*" "%ROOT%\ocrlib\src\main\java\" >nul
copy /y "%TMP%\OcrLibrary\src\main\assets\*.onnx" "%ROOT%\ocrlib\src\main\assets\" >nul
copy /y "%TMP%\LICENSE" "%ROOT%\ocrlib\UPSTREAM-LICENSE" >nul
rmdir /s /q "%TMP%"
echo Done. Models:
dir "%ROOT%\ocrlib\src\main\assets"
