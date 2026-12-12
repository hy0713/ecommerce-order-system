package com.ecommerce.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class RabbitMQConfig {

    public static final String ORDER_EXCHANGE = "order.exchange";

    public static final String WAIT_QUEUE = "order.wait.queue";

    public static final String DLX_EXCHANGE = "order.dlx.exchange";

    public static final String DELAY_QUEUE = "order.delay.queue";

    public static final String FAIL_EXCHANGE = "order.fail.exchange";

    public static final String FAIL_QUEUE = "order.timeout.failed.queue";

    public static final String DLX_ROUTING_KEY = "order.delay";

    public static final String WAIT_ROUTING_KEY = "order.wait";

    public static final String FAIL_ROUTING_KEY = "order.timeout.failed";

    @Value("${ecommerce.order.expire-minutes:30}")
    private double expireMinutes;

    @Bean
    public DirectExchange orderExchange() {
        return new DirectExchange(ORDER_EXCHANGE, true, false);
    }

    @Bean
    public Queue waitQueue() {
        Map<String, Object> args = new HashMap<>();
        args.put("x-message-ttl", (long) (expireMinutes * 60 * 1000));
        args.put("x-dead-letter-exchange", DLX_EXCHANGE);
        args.put("x-dead-letter-routing-key", DLX_ROUTING_KEY);
        return QueueBuilder.durable(WAIT_QUEUE).withArguments(args).build();
    }

    @Bean
    public DirectExchange dlxExchange() {
        return new DirectExchange(DLX_EXCHANGE, true, false);
    }

    @Bean
    public Queue delayQueue() {
        Map<String, Object> args = new HashMap<>();
        args.put("x-dead-letter-exchange", FAIL_EXCHANGE);
        args.put("x-dead-letter-routing-key", FAIL_ROUTING_KEY);
        return QueueBuilder.durable(DELAY_QUEUE).withArguments(args).build();
    }

    @Bean
    public DirectExchange failExchange() {
        return new DirectExchange(FAIL_EXCHANGE, true, false);
    }

    @Bean
    public Queue failQueue() {
        return new Queue(FAIL_QUEUE, true);
    }

    @Bean
    public Binding waitBinding() {
        return BindingBuilder.bind(waitQueue()).to(orderExchange()).with(WAIT_ROUTING_KEY);
    }

    @Bean
    public Binding dlxBinding() {
        return BindingBuilder.bind(delayQueue()).to(dlxExchange()).with(DLX_ROUTING_KEY);
    }

    @Bean
    public Binding failBinding() {
        return BindingBuilder.bind(failQueue()).to(failExchange()).with(FAIL_ROUTING_KEY);
    }
}
