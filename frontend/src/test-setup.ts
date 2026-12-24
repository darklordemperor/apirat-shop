// Test files share a browser window. What one leaves in its storage would change what the pages of the next one load
beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
});
