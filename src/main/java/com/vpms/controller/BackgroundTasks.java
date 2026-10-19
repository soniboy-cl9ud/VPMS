package com.vpms.controller;

import java.util.concurrent.Callable;
import java.util.function.Consumer;

/** Shared executor and screen-version guard supplied by the application controller. */
public interface BackgroundTasks {
    <T> void submit(Callable<T> work, Consumer<T> success, Consumer<Throwable> failure);
}
