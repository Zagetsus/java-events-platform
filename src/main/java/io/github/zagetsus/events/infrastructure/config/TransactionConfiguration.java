package io.github.zagetsus.events.infrastructure.config;

import org.springframework.boot.transaction.autoconfigure.TransactionManagerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

@Configuration(proxyBeanMethods = false)
public class TransactionConfiguration {

    @Bean
    TransactionManagerCustomizer<DataSourceTransactionManager> validateExistingTransactions() {
        return manager -> manager.setValidateExistingTransaction(true);
    }
}
