package course.ops;

import course.ops.Orders.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.ListIterator;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

final class OrderWorkbook {
    private static final String MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    private OrderWorkbook() {}

    static byte[] build(List<Row> orders, List<Line> items, Totals effective) {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes,StandardCharsets.UTF_8)) {
            packageEntries(zip, List.of("订单汇总","商品明细","状态说明"));
            Map<Long,Row> byId = new HashMap<>();
            XMLStreamWriter sheet = sheet(zip,1);
            row(sheet,"订单编号","订单日期","客户","经办人","成交部门","销售平台","订单状态","订单金额","有效金额贡献");
            for (Row order : orders) {
                byId.put(order.id(),order);
                row(sheet,order.orderNo(),order.businessDate(),order.customerName(),order.employeeName(),order.departmentName(),
                        platform(order),order.status().label(),order.totalAmount(),
                        order.status().effective() ? order.totalAmount() : BigDecimal.ZERO);
            }
            row(sheet,"已完成合计","","","","","","",effective.amount(),effective.amount());
            row(sheet,"已完成笔数",effective.count());
            finish(sheet,zip);
            sheet = sheet(zip,2);
            row(sheet,"订单编号","销售平台","订单状态","明细序号","商品","数量","成交单价","行金额");
            for (Line item : items) {
                Row order = byId.get(item.orderId());
                row(sheet,order.orderNo(),platform(order),order.status().label(),item.displayOrder(),item.productName(),
                        item.quantity(),item.unitPrice(),item.lineAmount());
            }
            finish(sheet,zip);
            stateSheet(zip,3);
        } catch (IOException | XMLStreamException failure) {
            throw new IllegalStateException("无法生成 Excel",failure);
        }
        return bytes.toByteArray();
    }

    /** 导入模板：只有表头与状态说明，避免误把示例数据当成真实订单。 */
    static byte[] template() {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes,StandardCharsets.UTF_8)) {
            packageEntries(zip, List.of("订单导入","状态说明"));
            XMLStreamWriter sheet = sheet(zip,1);
            row(sheet, OrderImport.HEADERS.toArray());
            row(sheet,"DEMO-1001","2026-11-01","模拟演示客户东区","DEMO-01","TMALL","已完成","DEMO-01",2);
            row(sheet,"DEMO-1002","2026-11-02","模拟演示客户东区","DEMO-01","","待返回","DEMO-02",1);
            finish(sheet,zip);
            stateSheet(zip,2);
        } catch (IOException | XMLStreamException failure) {
            throw new IllegalStateException("无法生成导入模板",failure);
        }
        return bytes.toByteArray();
    }

    private static void stateSheet(ZipOutputStream zip, int index) throws IOException, XMLStreamException {
        XMLStreamWriter sheet = sheet(zip,index);
        row(sheet,"订单状态","状态说明","是否计入有效业绩","使用提示");
        row(sheet,Status.COMPLETED.label(),"订单已成交并完成交付或收款","是","计入销售额、客户排行与员工业绩排行");
        row(sheet,Status.PENDING.label(),"已下单但尚未完成交付或收款","否","待确认完成后由部门负责人改为已完成");
        row(sheet,Status.RETURNING.label(),"客户申请退货或换货，处理中","否","退货完成后退回库存并改为无效");
        row(sheet,Status.VOID.label(),"已作废订单，保留记录不可删除","否","无效订单只能恢复为已完成，操作需填写原因");
        finish(sheet,zip);
    }

    private static String platform(Row order) {
        return order.platformName() == null || order.platformName().isBlank() ? "线下自营" : order.platformName();
    }

    private static void packageEntries(ZipOutputStream zip, List<String> names) throws IOException {
        var types = new StringBuilder("""
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                """);
        var sheets = new StringBuilder();
        var rels = new StringBuilder();
        ListIterator<String> iterator = names.listIterator();
        while (iterator.hasNext()) {
            int index = iterator.nextIndex() + 1;
            String name = iterator.next();
            types.append("<Override PartName=\"/xl/worksheets/sheet").append(index)
                    .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>\n");
            sheets.append("<sheet name=\"").append(name).append("\" sheetId=\"").append(index)
                    .append("\" r:id=\"rId").append(index).append("\"/>");
            rels.append("<Relationship Id=\"rId").append(index).append("\" Type=\"").append(REL)
                    .append("/worksheet\" Target=\"worksheets/sheet").append(index).append(".xml\"/>");
        }
        types.append("""
                  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
                </Types>""");
        entry(zip,"[Content_Types].xml",types.toString());
        entry(zip,"_rels/.rels",relationships("<Relationship Id=\"rId1\" Type=\""+REL+"/officeDocument\" Target=\"xl/workbook.xml\"/>"));
        entry(zip,"xl/workbook.xml","<workbook xmlns=\""+MAIN+"\" xmlns:r=\""+REL+"\"><sheets>"+sheets+"</sheets></workbook>");
        entry(zip,"xl/_rels/workbook.xml.rels",relationships(rels
                +"<Relationship Id=\"rId"+(names.size()+1)+"\" Type=\""+REL+"/styles\" Target=\"styles.xml\"/>"));
        entry(zip,"xl/styles.xml","""
                <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                <fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts>
                <fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>
                <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
                <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
                <cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
                <xf numFmtId="4" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/></cellXfs>
                <cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
                </styleSheet>""");
    }

    private static String relationships(String body) {
        return "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"+body+"</Relationships>";
    }

    private static void entry(ZipOutputStream zip, String name, String value) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(value.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static XMLStreamWriter sheet(ZipOutputStream zip,int index) throws IOException, XMLStreamException {
        zip.putNextEntry(new ZipEntry("xl/worksheets/sheet"+index+".xml"));
        XMLStreamWriter writer = XMLOutputFactory.newFactory().createXMLStreamWriter(zip,"UTF-8");
        writer.writeStartDocument("UTF-8","1.0");
        writer.writeStartElement("worksheet");
        writer.writeDefaultNamespace(MAIN);
        writer.writeStartElement("sheetData");
        return writer;
    }

    private static void finish(XMLStreamWriter writer,ZipOutputStream zip) throws IOException,XMLStreamException {
        writer.writeEndElement();
        writer.writeEndElement();
        writer.writeEndDocument();
        writer.flush();
        zip.closeEntry();
    }

    private static void row(XMLStreamWriter writer,Object... values) throws XMLStreamException {
        writer.writeStartElement("row");
        for (Object value : values) {
            writer.writeStartElement("c");
            if (value instanceof Number number) {
                if (number instanceof BigDecimal decimal) {
                    writer.writeAttribute("s","1");
                    writer.writeStartElement("v");
                    writer.writeCharacters(decimal.toPlainString());
                } else {
                    writer.writeStartElement("v");
                    writer.writeCharacters(number.toString());
                }
                writer.writeEndElement();
            } else {
                writer.writeAttribute("t","inlineStr");
                writer.writeStartElement("is");
                writer.writeStartElement("t");
                writer.writeAttribute("xml","http://www.w3.org/XML/1998/namespace","space","preserve");
                // Typed string cells cannot be evaluated as spreadsheet formulas.
                writer.writeCharacters(value.toString().replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\uFFFE\\uFFFF]",""));
                writer.writeEndElement();
                writer.writeEndElement();
            }
            writer.writeEndElement();
        }
        writer.writeEndElement();
    }
}