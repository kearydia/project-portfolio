package course.ops;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/** 不依赖第三方库读取 .xlsx：解压后按 StAX 解析共享字符串与第一张工作表。 */
final class OrderImport {
    static final List<String> HEADERS = List.of("外部单号","订单日期","客户名称","经办人编号","平台编码","订单状态","商品SKU","数量");
    private static final Set<String> REQUIRED = Set.of("订单日期","客户名称","商品SKU","数量");
    private static final int MAX_ROWS = 5000;

    record Row(int line, String externalNo, String date, String customer, String employeeNo,
               String platformCode, String status, String sku, String quantity) {}

    record Table(List<String> headers, List<Row> rows) {}

    private OrderImport() {}

    static Table read(byte[] bytes) {
        Map<Integer,String> shared = new HashMap<>();
        List<List<String>> sheet = null;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8)) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                String name = entry.getName();
                if ("xl/sharedStrings.xml".equals(name)) {
                    sharedStrings(shared, entryBytes(zip));
                } else if ("xl/worksheets/sheet1.xml".equals(name)) {
                    sheet = rows(shared, entryBytes(zip));
                }
            }
        } catch (java.io.IOException | XMLStreamException failure) {
            throw Api.invalid("无法读取 Excel 文件，请使用系统下载的 .xlsx 模板");
        }
        if (sheet == null || sheet.isEmpty()) {
            throw Api.invalid("Excel 中没有可导入的数据");
        }
        List<String> headers = new ArrayList<>();
        for (String cell : sheet.get(0)) {
            headers.add(cell == null ? "" : cell.strip());
        }
        Map<String,Integer> columns = new HashMap<>();
        for (int index = 0; index < headers.size(); index++) {
            if (!headers.get(index).isEmpty()) {
                columns.putIfAbsent(headers.get(index), index);
            }
        }
        for (String required : REQUIRED) {
            if (!columns.containsKey(required)) {
                throw Api.invalid("导入模板缺少列：" + required);
            }
        }
        List<Row> rows = new ArrayList<>();
        for (int index = 1; index < sheet.size(); index++) {
            List<String> cells = sheet.get(index);
            Row row = new Row(index + 1, cell(cells, columns, "外部单号"), cell(cells, columns, "订单日期"),
                    cell(cells, columns, "客户名称"), cell(cells, columns, "经办人编号"),
                    cell(cells, columns, "平台编码"), cell(cells, columns, "订单状态"),
                    cell(cells, columns, "商品SKU"), cell(cells, columns, "数量"));
            if (List.of(row.externalNo(), row.date(), row.customer(), row.employeeNo(), row.platformCode(),
                    row.status(), row.sku(), row.quantity()).stream().allMatch(String::isBlank)) {
                continue;
            }
            rows.add(row);
        }
        if (rows.isEmpty()) {
            throw Api.invalid("Excel 中没有可导入的数据");
        }
        return new Table(headers, rows);
    }

    private static String cell(List<String> cells, Map<String,Integer> columns, String name) {
        Integer index = columns.get(name);
        return index == null || index >= cells.size() || cells.get(index) == null ? "" : cells.get(index).strip();
    }

    private static byte[] entryBytes(ZipInputStream zip) throws java.io.IOException {
        var buffer = new ByteArrayOutputStream();
        zip.transferTo(buffer);
        zip.closeEntry();
        return buffer.toByteArray();
    }

    private static void sharedStrings(Map<Integer,String> values, byte[] xml) throws XMLStreamException {
        XMLStreamReader reader = XMLInputFactory.newFactory().createXMLStreamReader(new ByteArrayInputStream(xml));
        StringBuilder text = null;
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT && "si".equals(reader.getLocalName())) {
                text = new StringBuilder();
            } else if (event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA) {
                if (text != null) {
                    text.append(reader.getText());
                }
            } else if (event == XMLStreamConstants.END_ELEMENT && "si".equals(reader.getLocalName()) && text != null) {
                values.put(values.size(), text.toString());
                text = null;
            }
        }
    }

    private static List<List<String>> rows(Map<Integer,String> shared, byte[] xml) throws XMLStreamException {
        List<List<String>> result = new ArrayList<>();
        XMLStreamReader reader = XMLInputFactory.newFactory().createXMLStreamReader(new ByteArrayInputStream(xml));
        List<String> row = null;
        StringBuilder value = null;
        String type = null;
        int column = -1;
        boolean formula = false;
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                switch (reader.getLocalName()) {
                    case "row" -> {
                        if (result.size() >= MAX_ROWS) {
                            throw Api.invalid("单次导入最多 " + MAX_ROWS + " 行，请拆分文件");
                        }
                        row = new ArrayList<>();
                    }
                    case "c" -> {
                        column = column(reader.getAttributeValue(null, "r"));
                        type = reader.getAttributeValue(null, "t");
                        value = new StringBuilder();
                    }
                    case "v", "t" -> {
                        if (value == null) {
                            value = new StringBuilder();
                        }
                    }
                    case "f" -> formula = true;
                    default -> { }
                }
            } else if (event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA) {
                if (value != null && !formula) {
                    value.append(reader.getText());
                }
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                switch (reader.getLocalName()) {
                    case "c" -> {
                        if (row != null && column >= 0) {
                            put(row, column, text(type, value == null ? "" : value.toString(), shared));
                        }
                        column = -1;
                        type = null;
                        value = null;
                    }
                    case "f" -> formula = false;
                    case "row" -> {
                        if (row != null) {
                            result.add(row);
                        }
                        row = null;
                    }
                    default -> { }
                }
            }
        }
        return result;
    }

    private static String text(String type, String raw, Map<Integer,String> shared) {
        String value = raw;
        if ("s".equals(type)) {
            try {
                value = shared.getOrDefault(Integer.parseInt(raw.strip()), "");
            } catch (NumberFormatException failure) {
                value = "";
            }
        }
        return value.strip();
    }

    private static void put(List<String> row, int column, String value) {
        while (row.size() <= column) {
            row.add("");
        }
        row.set(column, value);
    }

    private static int column(String reference) {
        if (reference == null) {
            return -1;
        }
        int index = 0;
        int letters = 0;
        while (letters < reference.length() && Character.isLetter(reference.charAt(letters))) {
            index = index * 26 + (Character.toUpperCase(reference.charAt(letters)) - 'A' + 1);
            letters++;
        }
        return letters == 0 ? -1 : index - 1;
    }
}