package org.ipan.nrgyrent.dashboard.api;

import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.OrderDto;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@Service
@RequiredArgsConstructor
public class DashboardOrdersExportService {
    public static final String XLSX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private static final int STREAMING_WINDOW_SIZE = 100;
    private static final int MAX_EXCEL_ROWS = 1_048_576;
    private static final DateTimeFormatter FILE_DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;

    private record ColumnSpec(String header, int widthChars) {
    }

    private static final List<ColumnSpec> COLUMNS = List.of(
            new ColumnSpec("ID", 10),
            new ColumnSpec("Дата", 20),
            new ColumnSpec("Ник", 18),
            new ColumnSpec("Имя", 20),
            new ColumnSpec("Тип баланса", 14),
            new ColumnSpec("Группа", 18),
            new ColumnSpec("Провайдер", 12),
            new ColumnSpec("Тариф", 18),
            new ColumnSpec("Транзакции", 12),
            new ColumnSpec("Энергия", 14),
            new ColumnSpec("Сумма (TRX)", 15),
            new ColumnSpec("Комиссия (TRX)", 16),
            new ColumnSpec("Реф. отчисления (TRX)", 21),
            new ColumnSpec("Остаток реф. (TRX)", 19),
            new ColumnSpec("Прибыль (TRX)", 16),
            new ColumnSpec("Активация (TRX)", 16),
            new ColumnSpec("Статус", 14),
            new ColumnSpec("Получатель", 38),
            new ColumnSpec("Кошелёк пополнения", 38),
            new ColumnSpec("№ Заказа (Serial)", 36),
            new ColumnSpec("Транзакция (TxID)", 40),
            new ColumnSpec("Correlation ID", 36),
            new ColumnSpec("Автоделегация ID", 17)
    );

    @FunctionalInterface
    public interface OutputStreamOpener {
        OutputStream open() throws IOException;
    }

    private final DashboardAnalyticsRepository analyticsRepository;

    public String buildFilename(Instant from, Instant to, String status, String timezone) {
        ZoneId zone = resolveZone(timezone);
        StringBuilder name = new StringBuilder("orders");
        if (status != null && !status.isBlank()) {
            String safeStatus = status.trim().toLowerCase().replaceAll("[^a-z0-9_-]", "");
            if (!safeStatus.isEmpty()) {
                name.append('_').append(safeStatus);
            }
        }
        if (from != null && to != null) {
            name.append('_').append(FILE_DATE_FMT.format(from.atZone(zone).toLocalDate()))
                    .append('_').append(FILE_DATE_FMT.format(to.atZone(zone).toLocalDate()));
        } else if (from != null) {
            name.append("_from_").append(FILE_DATE_FMT.format(from.atZone(zone).toLocalDate()));
        } else if (to != null) {
            name.append("_to_").append(FILE_DATE_FMT.format(to.atZone(zone).toLocalDate()));
        } else {
            name.append("_all_").append(FILE_DATE_FMT.format(LocalDate.now(zone)));
        }
        name.append(".xlsx");
        return name.toString();
    }

    public void writeOrdersXlsx(
            Instant from,
            Instant to,
            List<String> loginsOrGroups,
            String firstName,
            String provider,
            String balanceType,
            String status,
            String query,
            String timezone,
            OutputStream out
    ) throws IOException {
        writeOrdersXlsx(from, to, loginsOrGroups, firstName, provider, balanceType, status, query, timezone, () -> out);
    }

    public void writeOrdersXlsx(
            Instant from,
            Instant to,
            List<String> loginsOrGroups,
            String firstName,
            String provider,
            String balanceType,
            String status,
            String query,
            String timezone,
            OutputStreamOpener streamOpener
    ) throws IOException {
        ZoneId zone = resolveZone(timezone);
        SXSSFWorkbook workbook = new SXSSFWorkbook(STREAMING_WINDOW_SIZE);
        workbook.setCompressTempFiles(true);
        try {
            SXSSFSheet sheet = workbook.createSheet("Заказы");
            sheet.createFreezePane(0, 1);

            DataFormat dataFormat = workbook.createDataFormat();

            CellStyle headerStyle = createHeaderStyle(workbook);
            CellStyle dateTimeStyle = workbook.createCellStyle();
            dateTimeStyle.setDataFormat(dataFormat.getFormat("dd.MM.yyyy HH:mm:ss"));

            CellStyle intStyle = workbook.createCellStyle();
            intStyle.setDataFormat(dataFormat.getFormat("#,##0"));

            CellStyle trxStyle = workbook.createCellStyle();
            trxStyle.setDataFormat(dataFormat.getFormat("#,##0.000"));

            CellStyle quotedTextStyle = workbook.createCellStyle();
            quotedTextStyle.setQuotePrefixed(true);

            Row headerRow = sheet.createRow(0);
            headerRow.setHeightInPoints(22f);
            for (int i = 0; i < COLUMNS.size(); i++) {
                ColumnSpec col = COLUMNS.get(i);
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(col.header());
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, col.widthChars() * 256);
            }

            AtomicInteger rowIdx = new AtomicInteger(1);
            analyticsRepository.streamOrdersForExport(
                    from, to, loginsOrGroups, firstName, provider, balanceType, status, query,
                    order -> {
                        int idx = rowIdx.get();
                        if (idx >= MAX_EXCEL_ROWS) {
                            return;
                        }
                        rowIdx.incrementAndGet();
                        writeOrderRow(sheet.createRow(idx), order, zone, dateTimeStyle, intStyle, trxStyle, quotedTextStyle);
                    }
            );

            int lastRowIdx = Math.max(rowIdx.get() - 1, 0);
            sheet.setAutoFilter(new CellRangeAddress(0, lastRowIdx, 0, COLUMNS.size() - 1));

            OutputStream out = streamOpener.open();
            workbook.write(out);
            out.flush();
        } finally {
            try {
                workbook.close();
            } finally {
                workbook.dispose();
            }
        }
    }

    private void writeOrderRow(
            Row row,
            OrderDto o,
            ZoneId zone,
            CellStyle dateTimeStyle,
            CellStyle intStyle,
            CellStyle trxStyle,
            CellStyle quotedTextStyle
    ) {
        if (o.id() != null) {
            row.createCell(0).setCellValue(o.id());
        }
        if (o.createdAt() != null) {
            Cell dateCell = row.createCell(1);
            dateCell.setCellValue(LocalDateTime.ofInstant(o.createdAt(), zone));
            dateCell.setCellStyle(dateTimeStyle);
        }
        setSafeString(row, 2, o.username(), quotedTextStyle);
        setSafeString(row, 3, o.firstName(), quotedTextStyle);
        setSafeString(row, 4, formatBalanceType(o.balanceType()), quotedTextStyle);
        setSafeString(row, 5, o.balanceLabel(), quotedTextStyle);
        setSafeString(row, 6, o.energyProvider(), quotedTextStyle);
        setSafeString(row, 7, o.tariffLabel(), quotedTextStyle);
        if (o.txAmount() != null) {
            Cell c = row.createCell(8);
            c.setCellValue(o.txAmount());
            c.setCellStyle(intStyle);
        }
        if (o.energyAmount() != null) {
            Cell c = row.createCell(9);
            c.setCellValue(o.energyAmount());
            c.setCellStyle(intStyle);
        }
        setTrxCell(row, 10, o.sunAmount(), trxStyle);
        setTrxCell(row, 11, o.providerFeeSun(), trxStyle);
        setTrxCell(row, 12, o.refCommissionSun(), trxStyle);
        setTrxCell(row, 13, o.refProfitRemainderSun(), trxStyle);
        setTrxCell(row, 14, o.profitSun(), trxStyle);
        setTrxCell(row, 15, o.activationFeeSun(), trxStyle);
        setSafeString(row, 16, o.orderStatus(), quotedTextStyle);
        setSafeString(row, 17, o.receiveAddress(), quotedTextStyle);
        setSafeString(row, 18, o.depositAddress(), quotedTextStyle);
        setSafeString(row, 19, o.serial(), quotedTextStyle);
        setSafeString(row, 20, o.txId(), quotedTextStyle);
        setSafeString(row, 21, o.correlationId(), quotedTextStyle);
        if (o.autodelegateSessionId() != null) {
            row.createCell(22).setCellValue(o.autodelegateSessionId());
        }
    }

    private static CellStyle createHeaderStyle(SXSSFWorkbook workbook) {
        Font font = workbook.createFont();
        font.setBold(true);

        CellStyle style = workbook.createCellStyle();
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setAlignment(HorizontalAlignment.LEFT);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBottomBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        return style;
    }

    private static void setTrxCell(Row row, int colIdx, long sunAmount, CellStyle trxStyle) {
        Cell cell = row.createCell(colIdx);
        cell.setCellValue(BigDecimal.valueOf(sunAmount, 6).doubleValue());
        cell.setCellStyle(trxStyle);
    }

    private static void setSafeString(Row row, int colIdx, String value, CellStyle quotedTextStyle) {
        if (value == null || value.isEmpty()) {
            return;
        }
        Cell cell = row.createCell(colIdx);
        cell.setCellValue(value);
        if (startsWithFormulaTrigger(value)) {
            cell.setCellStyle(quotedTextStyle);
        }
    }

    private static boolean startsWithFormulaTrigger(String value) {
        char first = value.charAt(0);
        return first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r';
    }

    private static String formatBalanceType(String balanceType) {
        if (balanceType == null) {
            return null;
        }
        return switch (balanceType) {
            case "GROUP" -> "Групповой";
            case "INDIVIDUAL" -> "Личный";
            default -> balanceType;
        };
    }

    static ZoneId resolveZone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(timezone.trim());
        } catch (DateTimeException ignored) {
            return ZoneOffset.UTC;
        }
    }
}
