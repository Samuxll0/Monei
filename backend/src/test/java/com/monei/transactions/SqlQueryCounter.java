package com.monei.transactions;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Utilidad de pruebas que contabiliza todas las sentencias SQL ejecutadas contra el {@link DataSource}
 * (tanto Hibernate/JPA como {@code JdbcTemplate}) para verificar ausencia de consultas N+1.
 */
@TestConfiguration(proxyBeanMethods = false)
public class SqlQueryCounter {

    private final AtomicInteger count = new AtomicInteger();

    public void reset() {
        count.set(0);
    }

    public int getCount() {
        return count.get();
    }

    void increment() {
        count.incrementAndGet();
    }

    @Bean
    static BeanPostProcessor dataSourceQueryCounterPostProcessor(SqlQueryCounter counter) {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
                if (bean instanceof DataSource dataSource) {
                    return wrapDataSource(dataSource, counter);
                }
                return bean;
            }
        };
    }

    private static DataSource wrapDataSource(DataSource delegate, SqlQueryCounter counter) {
        return (DataSource) Proxy.newProxyInstance(
                DataSource.class.getClassLoader(),
                new Class<?>[] {DataSource.class},
                (proxy, method, args) -> {
                    Object result = invoke(delegate, method, args);
                    if ("getConnection".equals(method.getName()) && result instanceof Connection connection) {
                        return wrapConnection(connection, counter);
                    }
                    return result;
                });
    }

    private static Connection wrapConnection(Connection delegate, SqlQueryCounter counter) {
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[] {Connection.class},
                (proxy, method, args) -> {
                    Object result = invoke(delegate, method, args);
                    if (result instanceof Statement statement) {
                        return wrapStatement(statement, counter);
                    }
                    return result;
                });
    }

    private static Statement wrapStatement(Statement delegate, SqlQueryCounter counter) {
        Class<?> statementInterface = Statement.class;
        if (delegate instanceof CallableStatement) {
            statementInterface = CallableStatement.class;
        } else if (delegate instanceof PreparedStatement) {
            statementInterface = PreparedStatement.class;
        }

        return (Statement) Proxy.newProxyInstance(
                Statement.class.getClassLoader(),
                new Class<?>[] {statementInterface},
                (proxy, method, args) -> {
                    if (method.getName().startsWith("execute")) {
                        counter.increment();
                    }
                    return invoke(delegate, method, args);
                });
    }

    private static Object invoke(Object target, java.lang.reflect.Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException ex) {
            throw ex.getTargetException();
        }
    }
}
