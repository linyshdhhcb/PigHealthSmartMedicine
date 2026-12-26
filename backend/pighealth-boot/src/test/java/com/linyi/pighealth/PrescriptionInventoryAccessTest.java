package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.linyi.pighealth.medicine.dto.PrescriptionStockRequests.Consumption;
import com.linyi.pighealth.medicine.mapper.PrescriptionStockMapper;
import com.linyi.pighealth.medicine.mapper.PrescriptionStockMapper.LotRow;
import com.linyi.pighealth.medicine.mapper.PrescriptionStockMapper.RxRow;
import com.linyi.pighealth.medicine.service.PrescriptionInventoryService;
import com.linyi.pighealth.medicine.vo.PrescriptionStockVO.Option;
import com.linyi.pighealth.medicine.vo.PrescriptionStockVO.Options;
import com.linyi.pighealth.medicine.vo.PrescriptionStockVO.Used;
import com.linyi.pighealth.system.exception.ApiError;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PrescriptionInventoryAccessTest {
    private final UUID farm = UUID.randomUUID(), rx = UUID.randomUUID(), worker = UUID.randomUUID();
    private final UUID other = UUID.randomUUID(), medicine = UUID.randomUUID(), lot = UUID.randomUUID();
    private final BigDecimal quantity = new BigDecimal("1.250");
    private final List<Consumption> input = List.of(new Consumption(medicine, lot, quantity, "mL", 7L));

    @ParameterizedTest
    @ValueSource(strings = {"DRAFT", "PENDING", "RETURNED", "WITHDRAWN", "ACTIVE", "PAUSED", "EXECUTED", "RELEASED"})
    void onlyTheEligibleAssigneeOfAnUnblockedActivePrescriptionMayReadAndConsume(String status) {
        for (UUID actor : List.of(worker, other)) {
            for (boolean eligible : List.of(true, false)) {
                for (boolean moved : List.of(false, true)) {
                    var mapper = mock(PrescriptionStockMapper.class);
                    var row = new RxRow(rx, true, worker, eligible, status, moved ? "POSITION_CHANGED" : null);
                    when(mapper.prescription(farm, rx)).thenReturn(List.of(row));
                    String scenario = "actor=" + actor + ", prescription=" + row;
                    if (!worker.equals(actor) || !eligible) {
                        assertDenied(mapper, actor, "ACTION_FORBIDDEN", scenario);
                    } else if (!status.equals("ACTIVE") || moved) {
                        assertDenied(mapper, actor, "RX_INVALID", scenario);
                    } else {
                        assertSingleIssue(mapper);
                    }
                }
            }
        }
    }

    @Test
    void prescriptionAbsentFromSelectedFarmCannotExposeOrConsumeLots() {
        var mapper = mock(PrescriptionStockMapper.class);
        when(mapper.prescription(farm, rx)).thenReturn(List.of());
        assertDenied(mapper, worker, "NOT_FOUND", "no prescription in selected farm");
    }

    private void assertDenied(PrescriptionStockMapper mapper, UUID actor, String code, String scenario) {
        var service = new PrescriptionInventoryService(mapper);
        assertThatThrownBy(() -> service.options(farm, rx, actor))
                .as(scenario).isInstanceOf(ApiError.class).hasMessage(code);
        assertThatThrownBy(() -> service.consume(farm, rx, actor, input, null))
                .as(scenario).isInstanceOf(ApiError.class).hasMessage(code);
        verify(mapper, never()).options(any(), any());
        verify(mapper, never()).executionEvent(any(), any());
        verify(mapper, never()).lockLots(any(), any());
        verify(mapper, never()).insertAction(any(), any(), any(), any(), any(), any());
        verify(mapper, never()).insertLinkedEvent(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), anyLong(), any(), any());
        verify(mapper, never()).updateBalance(any(), any(), any(), anyLong(), anyLong());
    }

    private void assertSingleIssue(PrescriptionStockMapper mapper) {
        var service = new PrescriptionInventoryService(mapper);
        var today = LocalDate.of(2026, 5, 1);
        var expiry = today.plusDays(90);
        var before = new BigDecimal("5.000");
        var after = new BigDecimal("3.750");
        var option = new Option(lot, medicine, "QA-1", "mL", before, expiry, 7L, "VALID", true, null);
        when(mapper.options(farm, rx)).thenReturn(List.of(option));
        assertThat(service.options(farm, rx, worker)).isEqualTo(new Options(true, false, List.of(option)));

        UUID execution = UUID.randomUUID(), action = UUID.randomUUID(), event = UUID.randomUUID();
        when(mapper.executionEvent(farm, rx)).thenReturn(execution);
        when(mapper.expectedMedicines(farm, rx)).thenReturn(List.of(medicine));
        when(mapper.lockLots(farm, List.of(lot))).thenReturn(List.of(
                new LotRow(lot, medicine, "QA-1", "mL", before, expiry, 7L, false)));
        when(mapper.today(farm)).thenReturn(today);
        when(mapper.insertAction(eq(farm), eq(rx), eq(execution), eq(worker), eq("EXECUTION"), anyString()))
                .thenReturn(action);
        when(mapper.insertLinkedEvent(eq(farm), eq(rx), eq(action), eq(lot), eq(worker), eq("ISSUE"),
                eq("PRESCRIPTION"), eq(quantity.negate()), eq(after), eq(8L), anyString(), isNull()))
                .thenReturn(event);
        when(mapper.updateBalance(farm, lot, after, 8L, 7L)).thenReturn(1);

        assertThat(service.consume(farm, rx, worker, input, null))
                .containsExactly(new Used(medicine, lot, "QA-1", "mL", quantity, event, null, null));
        verify(mapper).insertAction(any(), any(), any(), any(), any(), any());
        verify(mapper).insertLinkedEvent(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), anyLong(), any(), any());
        verify(mapper).updateBalance(farm, lot, after, 8L, 7L);
    }
}
