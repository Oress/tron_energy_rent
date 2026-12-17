package org.ipan.nrgyrent.dashboard;

import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.ipan.nrgyrent.dashboard.api.DashboardAnalyticsRepository;
import org.ipan.nrgyrent.dashboard.api.DashboardOrdersExportService;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.OrderDto;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

class DashboardOrdersExportServiceTest {

    @Test
    void writesValidXlsxWithTimezoneNumericTrxAndFormulaQuoteProtection() throws Exception {
        DashboardAnalyticsRepository repository = mock(DashboardAnalyticsRepository.class);
        OrderDto completed = new OrderDto(
                552L,
                Instant.parse("2026-12-06T11:00:00Z"),
                "referrer1",
                "=CMD|' /C calc'!A0",
                "INDIVIDUAL",
                null,
                1,
                65_000,
                "NETTS",
                "Стандартный",
                3_500_000L,
                500_000L,
                100_000L,
                1_635_000L,
                1_365_000L,
                "COMPLETED",
                "TREC1",
                "3bfa8a51serial",
                "txhash1",
                "corr-1",
                9001L,
                1_100_000L,
                312L,
                "TDEP1"
        );
        OrderDto refunded = new OrderDto(
                553L,
                Instant.parse("2026-12-06T12:30:15Z"),
                null,
                "Alex",
                "GROUP",
                "+INEX",
                2,
                131_000,
                "ITRX",
                "VIP",
                7_000_000L,
                0L,
                0L,
                5_570_000L,
                1_430_000L,
                "REFUNDED",
                "TREC2",
                "refserial",
                "txhash2",
                "corr-2",
                null,
                0L,
                null,
                "TDEP2"
        );

        doAnswer(invocation -> {
            Consumer<OrderDto> consumer = invocation.getArgument(8);
            consumer.accept(refunded);
            consumer.accept(completed);
            return null;
        }).when(repository).streamOrdersForExport(any(), any(), any(), any(), any(), any(), any(), any(), any());

        DashboardOrdersExportService service = new DashboardOrdersExportService(repository);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.writeOrdersXlsx(
                Instant.parse("2026-12-01T00:00:00Z"),
                Instant.parse("2026-12-31T23:59:59Z"),
                List.of(),
                null,
                null,
                null,
                null,
                null,
                "Europe/Kyiv",
                out
        );

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            assertEquals(1, wb.getNumberOfSheets());
            XSSFSheet sheet = wb.getSheet("Заказы");
            assertNotNull(sheet);
            assertEquals("ID", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("Прибыль (TRX)", sheet.getRow(0).getCell(14).getStringCellValue());
            assertEquals(2, sheet.getLastRowNum());

            // Row 1: refunded (Europe/Kyiv in Dec is UTC+2 -> 14:30:15)
            var row1 = sheet.getRow(1);
            assertEquals(553.0, row1.getCell(0).getNumericCellValue());
            assertEquals(LocalDateTime.of(2026, 12, 6, 14, 30, 15), row1.getCell(1).getLocalDateTimeCellValue());
            assertEquals("Групповой", row1.getCell(4).getStringCellValue());
            assertEquals("+INEX", row1.getCell(5).getStringCellValue());
            assertTrue(row1.getCell(5).getCellStyle().getQuotePrefixed());
            assertEquals(7.0, row1.getCell(10).getNumericCellValue(), 1e-6);
            assertEquals(5.57, row1.getCell(14).getNumericCellValue(), 1e-6);
            assertEquals("REFUNDED", row1.getCell(16).getStringCellValue());

            // Row 2: completed with formula-like firstName
            var row2 = sheet.getRow(2);
            assertEquals(552.0, row2.getCell(0).getNumericCellValue());
            assertEquals(LocalDateTime.of(2026, 12, 6, 13, 0, 0), row2.getCell(1).getLocalDateTimeCellValue());
            assertEquals("referrer1", row2.getCell(2).getStringCellValue());
            assertEquals("=CMD|' /C calc'!A0", row2.getCell(3).getStringCellValue());
            assertTrue(row2.getCell(3).getCellStyle().getQuotePrefixed());
            assertEquals("Личный", row2.getCell(4).getStringCellValue());
            assertEquals(65_000.0, row2.getCell(9).getNumericCellValue());
            assertEquals(3.5, row2.getCell(10).getNumericCellValue(), 1e-6);
            assertEquals(1.365, row2.getCell(11).getNumericCellValue(), 1e-6);
            assertEquals(0.5, row2.getCell(12).getNumericCellValue(), 1e-6);
            assertEquals(0.1, row2.getCell(13).getNumericCellValue(), 1e-6);
            assertEquals(1.635, row2.getCell(14).getNumericCellValue(), 1e-6);
            assertEquals(1.1, row2.getCell(15).getNumericCellValue(), 1e-6);
            assertEquals("TDEP1", row2.getCell(18).getStringCellValue());
            assertEquals(312.0, row2.getCell(22).getNumericCellValue());
        }
    }

    @Test
    void buildsSafeFilenamesWithTimezoneAndFallback() {
        DashboardOrdersExportService service = new DashboardOrdersExportService(mock(DashboardAnalyticsRepository.class));

        assertEquals(
                "orders_2026-12-01_2026-12-31.xlsx",
                service.buildFilename(
                        Instant.parse("2026-11-30T22:00:00Z"),
                        Instant.parse("2026-12-31T21:59:59Z"),
                        null,
                        "Europe/Kyiv"
                )
        );
        assertEquals(
                "orders_refunded_2026-12-01_2026-12-31.xlsx",
                service.buildFilename(
                        Instant.parse("2026-12-01T00:00:00Z"),
                        Instant.parse("2026-12-31T23:59:59Z"),
                        "REFUNDED",
                        "Invalid/Timezone"
                )
        );
        assertTrue(service.buildFilename(null, null, "", "UTC").matches("^orders_all_\\d{4}-\\d{2}-\\d{2}\\.xlsx$"));
    }
}
