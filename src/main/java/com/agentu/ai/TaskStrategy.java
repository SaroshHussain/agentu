package com.agentu.ai;

interface TaskStrategy {

    TaskType type();

    String prompt(String input);
}
