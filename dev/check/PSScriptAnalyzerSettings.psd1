# PSScriptAnalyzer settings for the kit scripts.
# The scripts are interactive tools: they print to the console on purpose (Write-Host) and use
# short internal function names, so the naming and ShouldProcess style rules are switched off.
@{
    Severity     = @('Error', 'Warning')
    ExcludeRules = @(
        'PSAvoidUsingWriteHost',
        'PSUseApprovedVerbs',
        'PSUseSingularNouns',
        'PSUseShouldProcessForStateChangingFunctions'
    )
}
