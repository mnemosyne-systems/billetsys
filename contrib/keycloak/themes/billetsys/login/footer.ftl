<#--
  Eclipse Public License - v 2.0

    THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
    PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
    OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
-->
<#macro content>
<footer class="billetsys-footer" data-billetsys-api="${properties.billetsysApiUrl!'http://localhost:5173'}">
    Copyright &copy; ${.now?string('yyyy')} Powered by
    <a href="https://github.com/mnemosyne-systems/billetsys" target="_blank" rel="noreferrer">billetsys</a>
</footer>
</#macro>
