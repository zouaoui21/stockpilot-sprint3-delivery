package com.stockpilot.activity;

import com.stockpilot.command.BusinessCommand;
import com.stockpilot.command.CommandExecutor;
import com.stockpilot.command.CompleteSaleCommand;
import com.stockpilot.command.FinalizeStocktakeCommand;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.repository.DocumentId;
import com.stockpilot.security.AccessDeniedException;
import com.stockpilot.service.DatabaseAccessException;
import com.stockpilot.service.UnitTestSupport;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ActivityLogListenerTest {

    private record Line(AuthenticatedUser user, String action, String description) {
    }

    private static final class CapturingRecorder implements ActivityRecorder {
        final List<Line> lines = new ArrayList<>();

        @Override
        public void record(AuthenticatedUser user, String actionType, String description) {
            lines.add(new Line(user, actionType, description));
        }
    }

    private static BusinessCommand<Object> command(Object result) {
        return new BusinessCommand<>() {
            @Override
            public String permission() {
                return "TRANSFER_CREATE";
            }

            @Override
            public String description() {
                return "Transfer stock between warehouses";
            }

            @Override
            public Object execute(Connection connection, AuthenticatedUser user) {
                return result;
            }
        };
    }

    @Test
    void aCompletedCommandIsRecordedWithItsPermissionAsTheActionType() {
        CapturingRecorder recorder = new CapturingRecorder();
        AuthenticatedUser user = UnitTestSupport.user();

        new ActivityLogListener(recorder).completed(command(null), user, null);

        assertEquals(List.of(new Line(user, "TRANSFER_CREATE", "Transfer stock between warehouses")), recorder.lines);
    }

    @Test
    void theNumberOfTheCreatedDocumentIsAppended() {
        CapturingRecorder recorder = new CapturingRecorder();
        new ActivityLogListener(recorder).completed(command(null), UnitTestSupport.user(), new DocumentId(4, "TR-000004"));
        assertEquals("Transfer stock between warehouses (TR-000004)", recorder.lines.get(0).description());
    }

    @Test
    void aSaleIsRecordedWithItsInvoiceNumber() {
        CapturingRecorder recorder = new CapturingRecorder();
        CompleteSaleCommand.Result sale = new CompleteSaleCommand.Result(new DocumentId(1, "S-000001"),
                new DocumentId(1, "INV-000001"), BigDecimal.TEN);
        new ActivityLogListener(recorder).completed(command(null), UnitTestSupport.user(), sale);
        assertTrue(recorder.lines.get(0).description().endsWith("(INV-000001)"));
    }

    @Test
    void aSaleWithoutAnInvoiceFallsBackToTheSaleNumber() {
        assertEquals("S-000001", ActivityLogListener.reference(
                new CompleteSaleCommand.Result(new DocumentId(1, "S-000001"), null, BigDecimal.TEN)));
    }

    @Test
    void aStocktakeIsRecordedWithItsNumber() {
        assertEquals("ST-000002", ActivityLogListener.reference(new FinalizeStocktakeCommand.Result("ST-000002", 5, 2, -3)));
    }

    @Test
    void unknownResultTypesAddNothing() {
        assertNull(ActivityLogListener.reference("a plain string"));
        assertNull(ActivityLogListener.reference(null));
    }

    @Test
    void aRecorderThatFailsNeverBreaksTheCommand() {
        ActivityRecorder failing = (user, action, description) -> {
            throw new IllegalStateException("log table is gone");
        };
        assertDoesNotThrow(() -> new ActivityLogListener(failing).completed(command(null), UnitTestSupport.user(), null));
    }

    // ---- the listener working together with the real CommandExecutor (Observer + Command)

    @Test
    void theExecutorNotifiesTheListenerOnlyAfterASuccessfulCommand() {
        CapturingRecorder recorder = new CapturingRecorder();
        CommandExecutor executor = new CommandExecutor(UnitTestSupport.transactions(),
                UnitTestSupport.sessionWith("TRANSFER_CREATE"));
        executor.addListener(new ActivityLogListener(recorder));

        Object result = executor.execute(command(new DocumentId(9, "TR-000009")));

        assertEquals(new DocumentId(9, "TR-000009"), result);
        assertEquals(1, recorder.lines.size());
        assertEquals("Transfer stock between warehouses (TR-000009)", recorder.lines.get(0).description());
        assertEquals(7L, recorder.lines.get(0).user().id());
    }

    @Test
    void aFailedCommandIsNotLogged() {
        CapturingRecorder recorder = new CapturingRecorder();
        CommandExecutor executor = new CommandExecutor(UnitTestSupport.transactions(),
                UnitTestSupport.sessionWith("TRANSFER_CREATE"));
        executor.addListener(new ActivityLogListener(recorder));
        BusinessCommand<Object> failing = new BusinessCommand<>() {
            @Override
            public String permission() {
                return "TRANSFER_CREATE";
            }

            @Override
            public String description() {
                return "Failing command";
            }

            @Override
            public Object execute(Connection connection, AuthenticatedUser user) throws SQLException {
                throw new SQLException("boom");
            }
        };

        assertThrows(DatabaseAccessException.class, () -> executor.execute(failing));
        assertTrue(recorder.lines.isEmpty());
    }

    @Test
    void aRefusedCommandIsNotLoggedEither() {
        CapturingRecorder recorder = new CapturingRecorder();
        CommandExecutor executor = new CommandExecutor(UnitTestSupport.transactions(), UnitTestSupport.sessionWith("OTHER"));
        executor.addListener(new ActivityLogListener(recorder));

        assertThrows(AccessDeniedException.class, () -> executor.execute(command(null)));
        assertTrue(recorder.lines.isEmpty());
    }
}
