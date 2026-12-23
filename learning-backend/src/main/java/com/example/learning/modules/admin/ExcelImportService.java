package com.example.learning.modules.admin;

import com.example.learning.common.exception.BizException;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Excel 导入/模板服务：封装 Apache POI 常用操作，供管理员批量导入场景复用。
 */
@Slf4j
@Service
public class ExcelImportService {

    private final DataFormatter formatter = new DataFormatter();

    /**
     * 读取 Excel 文件首个 Sheet 的所有行（第一行为表头）。
     * 返回每行一个 Map，键为表头名。
     */
    public List<Map<String, String>> parseSheet(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(400, "请上传 Excel 文件");
        }
        String name = file.getOriginalFilename();
        if (name == null || !(name.endsWith(".xlsx") || name.endsWith(".xls"))) {
            throw new BizException(400, "仅支持 .xlsx 或 .xls 格式");
        }
        List<Map<String, String>> rows = new ArrayList<>();
        try (InputStream is = file.getInputStream();
             Workbook wb = WorkbookFactory.create(is)) {
            Sheet sheet = wb.getSheetAt(0);
            if (sheet == null) return rows;
            Row headerRow = sheet.getRow(0);
            if (headerRow == null) {
                throw new BizException(400, "文件无表头");
            }
            List<String> headers = new ArrayList<>();
            for (Cell cell : headerRow) {
                headers.add(formatter.formatCellValue(cell).trim());
            }
            int lastRowNum = sheet.getLastRowNum();
            for (int r = 1; r <= lastRowNum; r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                Map<String, String> map = new LinkedHashMap<>();
                boolean hasContent = false;
                for (int c = 0; c < headers.size(); c++) {
                    Cell cell = row.getCell(c);
                    String value = cell == null ? "" : formatter.formatCellValue(cell).trim();
                    if (!value.isEmpty()) hasContent = true;
                    map.put(headers.get(c), value);
                }
                if (hasContent) {
                    map.put("__row", String.valueOf(r + 1));
                    rows.add(map);
                }
            }
        } catch (IOException ex) {
            throw new BizException(400, "读取 Excel 文件失败：" + ex.getMessage());
        }
        return rows;
    }

    /**
     * 生成 Excel 模板文件。
     */
    public byte[] generateTemplate(List<String> headers, List<Map<String, String>> sampleRows) {
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XSSFSheet sheet = wb.createSheet("模板");
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < headers.size(); i++) {
                headerRow.createCell(i).setCellValue(headers.get(i));
                sheet.setColumnWidth(i, 5000);
            }
            if (sampleRows != null) {
                for (int r = 0; r < sampleRows.size(); r++) {
                    Map<String, String> data = sampleRows.get(r);
                    Row row = sheet.createRow(r + 1);
                    for (int c = 0; c < headers.size(); c++) {
                        String val = data.get(headers.get(c));
                        row.createCell(c).setCellValue(val == null ? "" : val);
                    }
                }
            }
            wb.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new BizException(500, "生成模板失败：" + ex.getMessage());
        }
    }

    /**
     * 构造批量导入结果对象。
     */
    public static Map<String, Object> buildResult(int total, int success, List<Map<String, Object>> failed) {
        Map<String, Object> map = new HashMap<>();
        map.put("total", total);
        map.put("success", success);
        map.put("failed", failed);
        return map;
    }
}
