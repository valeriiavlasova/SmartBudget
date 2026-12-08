package pl.edu.finanseosobiste.data

enum class FinanceRule { INSUFFICIENT_FUNDS,GOAL_NOT_EMPTY,ALREADY_DONE,NOT_FOUND }
class FinanceRuleException(val rule: FinanceRule): IllegalArgumentException(rule.name)
