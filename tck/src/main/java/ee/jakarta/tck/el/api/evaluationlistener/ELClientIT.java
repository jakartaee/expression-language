/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v. 2.0, which is available at
 * http://www.eclipse.org/legal/epl-2.0.
 *
 * This Source Code may also be made available under the following Secondary
 * Licenses when the conditions for such availability set forth in the
 * Eclipse Public License v. 2.0 are satisfied: GNU General Public License,
 * version 2 with the GNU Classpath Exception, which is available at
 * https://www.gnu.org/software/classpath/license.html.
 *
 * SPDX-License-Identifier: EPL-2.0 OR GPL-2.0 WITH Classpath-exception-2.0
 */
package ee.jakarta.tck.el.api.evaluationlistener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.System.Logger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;

import jakarta.el.ELContext;
import jakarta.el.ELManager;
import jakarta.el.EvaluationListener;
import jakarta.el.ExpressionFactory;
import jakarta.el.MethodExpression;
import jakarta.el.PropertyNotWritableException;
import jakarta.el.ValueExpression;

import ee.jakarta.tck.el.common.util.SimpleBean;

public class ELClientIT {

    private static final Logger logger = System.getLogger(ELClientIT.class.getName());

    @BeforeEach
    void logStartTest(TestInfo testInfo) {
        logger.log(Logger.Level.INFO, "STARTING TEST : " + testInfo.getDisplayName());
    }

    @AfterEach
    void logFinishTest(TestInfo testInfo) {
        logger.log(Logger.Level.INFO, "FINISHED TEST : " + testInfo.getDisplayName());
    }

    @Test
    public void testValidExpression() throws Exception {
        doTestExpression("${'a' += 'b'}", "ab", true);
    }

    @Test
    public void testInvalidExpression() throws Exception {
        doTestExpression("${'a' + 'b'}", null, false);
    }

    private void doTestExpression(String expr, Object expectedResult, boolean valid) throws Exception {
        ELManager elm = new ELManager();
        ELContext elc = elm.getELContext();
        ExpressionFactory factory = ELManager.getExpressionFactory();

        TesterEvaluationListener listener = new TesterEvaluationListener();
        elc.addEvaluationListener(listener);

        ValueExpression ve = factory.createValueExpression(elc, expr, String.class);

        Object result = null;

        try {
            result = ve.getValue(elc);
        } catch (Exception e) {
            // Ignore
        }

        // Not strictly the purpose of this test but make sure the expected result is obtained
        if (valid) {
            if (result == null) {
                throw new Exception("Unexpected EL result of null");
            }
            if (!expectedResult.getClass().equals(result.getClass())) {
                throw new Exception("Unexpected EL result type of " + result.getClass());
            }
            if (!expectedResult.equals(result)) {
                throw new Exception("Unexpected EL result value of " + result);
            }
        }
        if (!listener.isBeforeEvaluationCalled()) {
            throw new Exception("EvaluationListener.beforeEvaluation() not called");
        }
        if (valid && !listener.isAfterEvaluationCalled()) {
            throw new Exception("EvaluationListener.afterEvaluation() not called after valid expression");
        }
        if (!valid && listener.isAfterEvaluationCalled()) {
            throw new Exception("EvaluationListener.afterEvaluation() called after invalid expression");
        }
    }

    /*
     * A bean is registered in the VariableMapper as a ValueExpression created by
     * ExpressionFactory.createValueExpression(Object, Class). Instances of ValueExpression created this way do not
     * call the listener. A second expression that references the variable is evaluated. The listener must be called
     * once only, for the expression that was evaluated, and not again for the variable.
     */
    @Test
    public void testVariableReferencedByGetValue() {
        VariableFixture f = new VariableFixture();
        f.bean.setIntention("initial");

        ValueExpression ve = f.factory.createValueExpression(f.elc, "${bean.intention}", String.class);
        f.listener.assertCounts(0, 0, "after creating the expression");

        Object result = ve.getValue(f.elc);

        assertEquals("initial", result);
        f.listener.assertCounts(1, 1, "after ValueExpression.getValue()");
        f.listener.assertOnlyEvaluated("${bean.intention}");
    }

    @Test
    public void testVariableReferencedBySetValue() {
        VariableFixture f = new VariableFixture();

        ValueExpression ve = f.factory.createValueExpression(f.elc, "${bean.intention}", String.class);
        f.listener.assertCounts(0, 0, "after creating the expression");

        ve.setValue(f.elc, "updated");

        assertEquals("updated", f.bean.getIntention());
        f.listener.assertCounts(1, 1, "after ValueExpression.setValue()");
        f.listener.assertOnlyEvaluated("${bean.intention}");
    }

    @Test
    public void testVariableReferencedByInvoke() {
        VariableFixture f = new VariableFixture();

        MethodExpression me = f.factory.createMethodExpression(f.elc, "${bean.setIntention}", null,
                new Class<?>[] { String.class });
        f.listener.assertCounts(0, 0, "after creating the expression");

        me.invoke(f.elc, new Object[] { "invoked" });

        assertEquals("invoked", f.bean.getIntention());
        f.listener.assertCounts(1, 1, "after MethodExpression.invoke()");
        f.listener.assertOnlyEvaluated("${bean.setIntention}");
    }

    @Test
    public void testVariableReferencedByInvokeWithParametersProvided() {
        VariableFixture f = new VariableFixture();

        MethodExpression me = f.factory.createMethodExpression(f.elc, "${bean.isName('Doug', 'Donahue')}",
                Boolean.class, new Class<?>[0]);
        f.listener.assertCounts(0, 0, "after creating the expression");

        Object result = me.invoke(f.elc, null);

        assertEquals(Boolean.TRUE, result);
        f.listener.assertCounts(1, 1, "after MethodExpression.invoke()");
        f.listener.assertOnlyEvaluated("${bean.isName('Doug', 'Donahue')}");
    }

    /*
     * Repeated evaluation notifies the listener once for each evaluation, not more.
     */
    @Test
    public void testVariableReferencedByRepeatedGetValue() {
        VariableFixture f = new VariableFixture();

        ValueExpression ve = f.factory.createValueExpression(f.elc, "${bean.intention}", String.class);

        for (int i = 1; i <= 3; i++) {
            ve.getValue(f.elc);
            f.listener.assertCounts(i, i, "after evaluation " + i);
        }
    }

    /*
     * A variable that is registered as a ValueExpression created from a String is a normal expression so the listener
     * is called for it as well as for the expression that references it: first for the outer expression and then, while
     * that is being evaluated, for the variable.
     */
    @Test
    public void testVariableFromStringExpressionNotifiesListener() {
        ExpressionFactory factory = ELManager.getExpressionFactory();
        ELContext elc = new ELManager().getELContext();
        TesterEvaluationListener listener = new TesterEvaluationListener();
        elc.addEvaluationListener(listener);

        elc.getVariableMapper().setVariable("answer", factory.createValueExpression(elc, "${1 + 2}", Long.class));
        ValueExpression ve = factory.createValueExpression(elc, "${answer * 2}", Long.class);
        listener.assertCounts(0, 0, "after creating the expressions");

        assertEquals(Long.valueOf(6), ve.getValue(elc));

        listener.assertCounts(2, 2, "after ValueExpression.getValue()");
        assertEquals(List.of("${answer * 2}", "${1 + 2}"), listener.getBeforeEvaluations());
        assertEquals(List.of("${1 + 2}", "${answer * 2}"), listener.getAfterEvaluations());
    }

    /*
     * Instances of ValueExpression created via ExpressionFactory.createValueExpression(Object, Class) do not call the
     * listener, including for getValue() and setValue(), even when they are used directly rather than as a variable.
     */
    @Test
    public void testInstanceValueExpressionDoesNotNotifyListener() {
        VariableFixture f = new VariableFixture();
        ValueExpression ve = f.factory.createValueExpression(f.bean, SimpleBean.class);

        assertSame(f.bean, ve.getValue(f.elc));
        assertThrows(PropertyNotWritableException.class, () -> ve.setValue(f.elc, f.bean));

        f.listener.assertCounts(0, 0, "after using a ValueExpression created from an object instance");
    }

    /*
     * The methods of a ValueExpression created via ExpressionFactory.createValueExpression(Object, Class), other than
     * getValue() and setValue() which are covered above, do not call the listener either.
     */
    @Test
    public void testInstanceValueExpressionOtherMethodsDoNotNotifyListener() {
        VariableFixture f = new VariableFixture();
        ValueExpression ve = f.factory.createValueExpression(f.bean, SimpleBean.class);
        ValueExpression other = f.factory.createValueExpression(f.bean, SimpleBean.class);

        assertEquals(SimpleBean.class, ve.getExpectedType());
        assertEquals(true, ve.isReadOnly(f.elc));
        ve.getType(f.elc);
        ve.getValueReference(f.elc);
        ve.getExpressionString();
        ve.isLiteralText();
        ve.equals(other);
        ve.hashCode();
        ve.toString();

        f.listener.assertCounts(0, 0, "after calling ValueExpression methods on an instance based expression");
    }

    /*
     * A MethodExpression created from text that is not an expression (a literal) calls the listener once for
     * invoke() and not for any of its other methods.
     */
    @Test
    public void testLiteralMethodExpressionNotifiesListenerForInvokeOnly() {
        ExpressionFactory factory = ELManager.getExpressionFactory();
        ELContext elc = new ELManager().getELContext();
        TesterEvaluationListener listener = new TesterEvaluationListener();
        elc.addEvaluationListener(listener);

        String expression = "plain text";
        MethodExpression me = factory.createMethodExpression(elc, expression, String.class, new Class<?>[0]);
        MethodExpression other = factory.createMethodExpression(elc, expression, String.class, new Class<?>[0]);

        assertEquals(expression, me.getExpressionString());
        assertEquals(true, me.isLiteralText());
        assertEquals(false, me.isParametersProvided());
        assertNotNull(me.getMethodInfo(elc));
        assertNotNull(me.getMethodReference(elc));
        me.equals(other);
        me.hashCode();
        me.toString();
        listener.assertCounts(0, 0, "after calling MethodExpression methods other than invoke()");

        assertEquals(expression, me.invoke(elc, null));

        listener.assertCounts(1, 1, "after MethodExpression.invoke()");
        listener.assertOnlyEvaluated(expression);
    }

    /*
     * Methods of ValueExpression, other than getValue() and setValue(), do not notify the listener, even though some
     * of them resolve the variable.
     */
    @Test
    public void testValueExpressionOtherMethodsDoNotNotifyListener() {
        VariableFixture f = new VariableFixture();
        String expression = "${bean.intention}";
        ValueExpression ve = f.factory.createValueExpression(f.elc, expression, String.class);
        ValueExpression other = f.factory.createValueExpression(f.elc, expression, String.class);

        assertEquals(String.class, ve.getExpectedType());
        assertEquals(expression, ve.getExpressionString());
        assertFalse(ve.isLiteralText());
        assertFalse(ve.isReadOnly(f.elc));
        assertEquals(String.class, ve.getType(f.elc));
        assertNotNull(ve.getValueReference(f.elc));
        ve.equals(other);
        ve.hashCode();
        ve.toString();

        f.listener.assertCounts(0, 0, "after calling ValueExpression methods other than getValue() and setValue()");
    }

    /*
     * Methods of MethodExpression, other than invoke(), do not notify the listener, even though some of them resolve
     * the variable.
     */
    @Test
    public void testMethodExpressionOtherMethodsDoNotNotifyListener() {
        VariableFixture f = new VariableFixture();
        String expression = "${bean.setIntention}";
        Class<?>[] paramTypes = new Class<?>[] { String.class };
        MethodExpression me = f.factory.createMethodExpression(f.elc, expression, null, paramTypes);
        MethodExpression other = f.factory.createMethodExpression(f.elc, expression, null, paramTypes);

        assertEquals(expression, me.getExpressionString());
        assertFalse(me.isLiteralText());
        assertFalse(me.isParametersProvided());
        assertNotNull(me.getMethodInfo(f.elc));
        me.equals(other);
        me.hashCode();
        me.toString();

        // Method expression with the parameters provided
        String expressionWithParameters = "${bean.isName('Doug', 'Donahue')}";
        MethodExpression meWithParameters = f.factory.createMethodExpression(f.elc, expressionWithParameters,
                Boolean.class, new Class<?>[0]);

        assertTrue(meWithParameters.isParametersProvided());
        assertNotNull(meWithParameters.getMethodInfo(f.elc));
        assertNotNull(meWithParameters.getMethodReference(f.elc));

        f.listener.assertCounts(0, 0, "after calling MethodExpression methods other than invoke()");
    }

    /*
     * Registers a SimpleBean as variable "bean" in the VariableMapper using
     * ExpressionFactory.createValueExpression(Object, Class) and adds a listener that counts the notifications.
     */
    private static class VariableFixture {
        final ExpressionFactory factory = ELManager.getExpressionFactory();
        final ELContext elc = new ELManager().getELContext();
        final SimpleBean bean = new SimpleBean();
        final TesterEvaluationListener listener = new TesterEvaluationListener();

        VariableFixture() {
            elc.getVariableMapper().setVariable("bean", factory.createValueExpression(bean, SimpleBean.class));
            elc.addEvaluationListener(listener);
        }
    }

    private static class TesterEvaluationListener extends EvaluationListener {

        private final List<String> beforeEvaluations = Collections.synchronizedList(new ArrayList<>());
        private final List<String> afterEvaluations = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void beforeEvaluation(ELContext context, String expression) {
            beforeEvaluations.add(expression);
        }

        @Override
        public void afterEvaluation(ELContext context, String expression) {
            afterEvaluations.add(expression);
        }

        public boolean isBeforeEvaluationCalled() {
            return !beforeEvaluations.isEmpty();
        }

        public boolean isAfterEvaluationCalled() {
            return !afterEvaluations.isEmpty();
        }

        public int getBeforeEvaluationCount() {
            return beforeEvaluations.size();
        }

        public int getAfterEvaluationCount() {
            return afterEvaluations.size();
        }

        List<String> getBeforeEvaluations() {
            return new ArrayList<>(beforeEvaluations);
        }

        List<String> getAfterEvaluations() {
            return new ArrayList<>(afterEvaluations);
        }

        void assertCounts(int expectedBefore, int expectedAfter, String when) {
            assertEquals(expectedBefore, getBeforeEvaluationCount(),
                    "Unexpected number of calls to beforeEvaluation() " + when + ": " + beforeEvaluations);
            assertEquals(expectedAfter, getAfterEvaluationCount(),
                    "Unexpected number of calls to afterEvaluation() " + when + ": " + afterEvaluations);
        }

        void assertOnlyEvaluated(String expression) {
            assertEquals(List.of(expression), beforeEvaluations);
            assertEquals(List.of(expression), afterEvaluations);
        }
    }
}
